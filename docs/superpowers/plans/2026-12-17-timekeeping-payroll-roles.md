# Timekeeping and Payroll Roles, Three Applications — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Split time and payroll duties into new Timekeeping and Payroll roles, lock time once a payroll is submitted, add a time changes report, and ship the desktop as three applications.

**Architecture:** One Flyway migration (V7) adds the roles and moves permissions; the backend enforces everything. A `TimeLock` component in the attendance module refuses time changes inside a submitted payroll. The desktop keeps one codebase; an `AppEdition` chosen by the `hris.app` system property decides which modules a build shows and which roles may sign in, and the package script builds three jpackage images.

**Tech Stack:** Java 21, Spring Boot 4, Flyway, PostgreSQL, JUnit 5 + MockMvc integration tests (`IntegrationTest`, `TestApi`, `TestUsers`), JavaFX, jpackage, PowerShell 5.1.

**Spec:** `docs/superpowers/specs/2026-12-17-timekeeping-payroll-roles-design.md`

## Global Constraints

- Never commit to Git (project rule overrides the skill's commit steps: every "Commit" step below is "do not commit; leave changes in the working tree").
- Never hardcode secrets; never insert fake production records (test data only in `hris_test` through tests).
- Authorization is enforced in the backend; desktop hiding is convenience only.
- Role codes exactly: `TIMEKEEPING` (name "Timekeeping"), `PAYROLL` (name "Payroll"). Existing codes unchanged.
- Application names exactly: "HRIS HR & Admin", "HRIS Timekeeping", "HRIS Payroll"; `hris.app` values `HR`, `TIMEKEEPING`, `PAYROLL`.
- Wrong-app message exactly: "This account cannot use {app name}. Use the application for your role."
- Lock message format: "Time for {start} to {end} is locked: payroll is {status lowercase}. Ask Payroll to return it to draft first." (FINALIZED: "...payroll is finalized. Enter a correction as an adjustment in the next payroll.") Error code `TIME_LOCKED`, HTTP 422 via `BusinessRuleException`.
- UI: no emoji, existing styles only.
- Full test command (stop any running servers first):
  `export JAVA_HOME=/c/Users/BARS/tools/jdk-21.0.13.1+2 HRIS_TEST_DB_URL=jdbc:postgresql://localhost:5432/hris_test HRIS_TEST_DB_USERNAME=hris_test; export HRIS_TEST_DB_PASSWORD=$(powershell.exe -NoProfile -Command "[Environment]::GetEnvironmentVariable('HRIS_TEST_DB_PASSWORD','User')" | tr -d '\r'); ./mvnw -o clean verify`
  A single test class: same exports, then `./mvnw -o -pl hris-backend -am verify -Dit.test=ClassName -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false` (check the pom for the exact failsafe/surefire property names before first use).

## Review Focus

1. **Existing tests that use HR for payroll or time edits** — after V7 they must get 403; tests that relied on HR preparing payroll must switch to `PAYROLL` (and approvals to `ACCOUNTING`), not be deleted. Task 1 owns this.
2. **Overnight shift out-punch after midnight on the day after a locked period** — must be refused (previous-date check before 12:00). Test in Task 2.
3. **Cancelled or draft runs** — must not lock anything; returning a run to draft must unlock immediately. Test in Task 2.
4. **Employee not in the run** (hired after the run was computed) — their time for that period stays editable; the lock is per employee via `payroll_details`. Test in Task 2.
5. **Administrator in every application, and a multi-role user (e.g. HR + TIMEKEEPING)** — allowed into each app one of their roles fits; a Supervisor opening HRIS Payroll is refused. Test in Task 4.

---

### Task 1: Roles and permissions migration (V7)

**Files:**
- Create: `hris-backend/src/main/resources/db/migration/V7__timekeeping_payroll_roles.sql`
- Modify: `hris-backend/src/test/java/com/company/hris/migration/MigrationIntegrationTest.java` (role list assertion at line ~36)
- Modify: tests that use `"HR"` for punches/overtime/payroll: `attendance/AttendanceApiIntegrationTest.java`, `attendance/AttendanceAuthorizationIntegrationTest.java`, `payroll/PayrollApiIntegrationTest.java`, `payroll/PayrollAuthorizationIntegrationTest.java`, `reports/ReportsIntegrationTest.java` (and any other that fails)
- Create: `hris-backend/src/test/java/com/company/hris/security/RoleSeparationIntegrationTest.java`

**Interfaces:**
- Produces: roles `TIMEKEEPING`, `PAYROLL` usable as `testUsers.create("TIMEKEEPING")` / `create("PAYROLL")`; `payroll_settings.require_separate_approver = true`.

- [ ] **Step 1: Write the failing tests**

`MigrationIntegrationTest`: role list becomes `containsExactly("ACCOUNTING", "ADMIN", "EMPLOYEE", "HR", "PAYROLL", "SUPERVISOR", "TIMEKEEPING")`; add `separateApproverIsOnByDefault()` asserting `select require_separate_approver from payroll_settings` is `true`; add a matrix test reading `role_permissions` that asserts exactly (sorted):
- TIMEKEEPING: `ATTENDANCE_MANAGE, ATTENDANCE_READ, EMPLOYEE_READ, LEAVE_READ, OVERTIME_APPROVE`
- PAYROLL: `ATTENDANCE_READ, COMPENSATION_READ, EMPLOYEE_READ, EMPLOYEE_SENSITIVE_READ, LEAVE_READ, PAYROLL_PREPARE, PAYROLL_READ`
- ACCOUNTING: `ATTENDANCE_READ, COMPENSATION_READ, EMPLOYEE_READ, EMPLOYEE_SENSITIVE_READ, LEAVE_READ, PAYROLL_APPROVE, PAYROLL_READ, PAYROLL_SETTINGS`
- HR: all `EMPLOYEE` module, all `LEAVE` module, `ATTENDANCE_READ, SCHEDULE_MANAGE`; none of `ATTENDANCE_MANAGE, OVERTIME_APPROVE, PAYROLL_*`
- ADMIN: still every permission (existing test).

`RoleSeparationIntegrationTest` (HTTP level, employee created by an `HR` user via `AttendanceFixtures.createEmployee`):
- `hrCannotEditTimeOrTouchPayroll`: HR `POST /employees/{id}/punches` → 403, `PUT .../overtime-approvals` → 403, `POST /attendance/punch-imports` → 403, `GET /payroll-runs` → 403, `POST /payroll-runs` → 403; HR `GET .../punches` → 200.
- `timekeeperEditsTimeButNoPayroll`: TIMEKEEPING add punch → 201; `GET /payroll-runs` → 403; `POST /employees` → 403.
- `payrollPreparesButCannotApproveOrChangeSettings`: PAYROLL `GET /payroll-runs` → 200; approve/finalize → 403; `PUT /payroll/settings` → 403; add punch → 403.
- `accountingApprovesButCannotPrepare`: ACCOUNTING `POST /payroll-runs` → 403; `PUT /payroll/settings` (current version) → 200.

- [ ] **Step 2: Run them to verify they fail** — run `MigrationIntegrationTest` and `RoleSeparationIntegrationTest`. Expected: FAIL (roles missing).

- [ ] **Step 3: Write `V7__timekeeping_payroll_roles.sql`**

Insert the two roles (`system_role = true`, descriptions "Encodes and corrects time and approves overtime" / "Prepares payroll for approval"); grant by code lists above (`INSERT ... SELECT ... JOIN permissions p ON p.code IN (...)`); `DELETE FROM role_permissions` for HR on `ATTENDANCE_MANAGE, OVERTIME_APPROVE, PAYROLL_READ, PAYROLL_PREPARE` and for ACCOUNTING on `PAYROLL_PREPARE`; `UPDATE payroll_settings SET require_separate_approver = true WHERE id = 1`. Header comment: why (separation of duties) and that HR users must be given the new roles after upgrade.

- [ ] **Step 4: Fix existing tests** — run the full command; for each failure caused by HR doing time/payroll work, switch that actor to `TIMEKEEPING` / `PAYROLL` / `ACCOUNTING`; rename `hrPreparesButCannotApproveOrChangeSettings` in `PayrollAuthorizationIntegrationTest` to cover `PAYROLL`. Where a test approves its own submission, use a second user (setting is now on). Never weaken an assertion to make it pass.

- [ ] **Step 5: Run the full command.** Expected: BUILD SUCCESS.

- [ ] **Step 6: Do not commit.**

---

### Task 2: Time lock after payroll submission

**Files:**
- Create: `hris-backend/src/main/java/com/company/hris/attendance/application/TimeLock.java`
- Modify: `attendance/application/PunchService.java` (`addManual`, `voidPunch`), `attendance/application/OvertimeService.java` (`approve`, `revoke`), `attendance/application/PunchImportService.java` (row loop ~line 116)
- Create: `hris-backend/src/test/java/com/company/hris/attendance/TimeLockIntegrationTest.java`

**Interfaces:**
- Produces: `@Component TimeLock` with
  - `Optional<String> lockMessage(UUID employeeId, LocalDate workDate)` — empty when open.
  - `void requireOpen(UUID employeeId, LocalDate workDate)` — throws `BusinessRuleException("TIME_LOCKED", message)`.
  - `void requireOpenForPunch(UUID employeeId, Instant punchTime)` — checks the Manila date, and the previous date too when local time is before 12:00.
- Query (JdbcClient, plain SQL so attendance does not depend on the payroll module's classes): a row exists in `payroll_details d JOIN payroll_runs r ON r.id = d.run_id JOIN payroll_periods p ON p.id = r.period_id` where `d.employee_id = ?`, `r.status IN ('SUBMITTED','APPROVED','FINALIZED')`, `? BETWEEN p.start_date AND p.end_date`; return start, end, status of the first match.

- [ ] **Step 1: Write the failing tests** in `TimeLockIntegrationTest`, reusing the payroll setup helpers in `PayrollApiIntegrationTest` (settings, tax/contribution tables, `period(...)`) with dates in an unused year (e.g. 2041) so other tests' data is untouched:
  - `submittedPayrollLocksPunchesAndOvertime`: create employee + punches in period; PAYROLL creates, computes, submits run; TIMEKEEPING add punch in period → 422 with code `TIME_LOCKED` and message containing "is locked: payroll is submitted"; void an existing punch → 422; approve overtime → 422; revoke overtime → 422; add punch the day after the period end at 14:00 → 201.
  - `overnightOutPunchAfterPeriodEndIsLocked`: punch at `end+1` 03:00 → 422.
  - `returnToDraftUnlocks`: PAYROLL returns run to draft (with note) → TIMEKEEPING add punch → 201.
  - `cancelledRunDoesNotLock` (if cancel exists for drafts) and `employeeNotInRunIsNotLocked`: second employee hired after submission → add punch in period → 201.
  - `importWithLockedDateIsRejected`: CSV with one locked row and one open row → result `committed == false`, `errors` has the locked row's line with the lock message; nothing inserted.
  - `finalizedMessageSaysAdjustment`: after approve (ACCOUNTING) + finalize, message contains "adjustment in the next payroll".

- [ ] **Step 2: Run to verify fail.** Expected: punches return 201 instead of 422.

- [ ] **Step 3: Implement `TimeLock`** and call it: `addManual` (before duplicate check) via `requireOpenForPunch`; `voidPunch` with the voided punch's time; `OvertimeService.approve`/`revoke` via `requireOpen(employeeId, workDate)`; import loop adds `lockMessage` as a row problem after the existing checks.

- [ ] **Step 4: Run the class, then the full command.** Expected: PASS / BUILD SUCCESS.

- [ ] **Step 5: Do not commit.**

---

### Task 3: Time changes report (backend)

**Files:**
- Create: `hris-backend/src/main/java/com/company/hris/reports/application/TimeChangeReports.java`
- Modify: `reports/api/ReportController.java` (new endpoint next to `/overtime`)
- Modify: `hris-backend/src/test/java/com/company/hris/reports/ReportsIntegrationTest.java`

**Interfaces:**
- Produces: `GET /api/v1/reports/time-changes?from=&to=&format=` with `@PreAuthorize("hasAuthority('ATTENDANCE_READ')")`, rendered by the existing `ReportRenderer` (JSON preview, `xlsx`, `pdf` like the other reports).
- `TimeChangeReports.timeChanges(LocalDate from, LocalDate to): ReportResponse` — title "Time changes", range checked with the same 93-day rule as `AttendanceReports.MAX_DAYS_ALL` (reuse `ReportRanges`).
- Source: `audit_logs` where `action IN ('PUNCH_ADDED_MANUALLY','PUNCH_VOIDED','OVERTIME_APPROVED','OVERTIME_APPROVAL_REVOKED')`, `outcome = 'SUCCESS'`, `occurred_at` within [from 00:00, to+1 00:00) Manila; join `employees` on `entity_id` for number and name; ordered by `occurred_at`.
- Columns: Changed at (Manila), By (actor_username), Employee no., Employee, Change ("Punch added", "Punch voided", "Overtime approved", "Overtime revoked"), Affects (punch time + type, or work date + minutes, from `details`), Reason (`details.reason`, blank if absent).

- [ ] **Step 1: Write failing tests** in `ReportsIntegrationTest`: TIMEKEEPING adds a punch (reason "Forgot to punch in") and approves overtime; `GET /reports/time-changes` as HR → 200 with rows containing "Punch added", the reason and the timekeeper's username; `format=pdf` → `application/pdf`; `format=xlsx` → 200; EMPLOYEE role → 403; range of 94 days → 422.
- [ ] **Step 2: Run to verify fail** (404).
- [ ] **Step 3: Implement** the service and endpoint.
- [ ] **Step 4: Run the class, then full command.** Expected: PASS.
- [ ] **Step 5: Do not commit.**

---

### Task 4: Desktop editions (three applications in one codebase)

**Files:**
- Create: `hris-desktop/src/main/java/com/company/hris/desktop/app/AppEdition.java`
- Create: `hris-desktop/src/test/java/com/company/hris/desktop/app/AppEditionTest.java`
- Modify: `app/HrisDesktopApp.java`, `views/MainShell.java`, `views/reports/ReportsView.java`, `controllers/LoginController.java`, `resources/fxml/login.fxml`, `components/SidebarNav` call site only

**Interfaces:**
- `enum AppEdition { HR, TIMEKEEPING, PAYROLL }` with:
  - `String displayName()` — "HRIS HR & Admin", "HRIS Timekeeping", "HRIS Payroll".
  - `Set<String> allowedRoles()` — HR: `HR, SUPERVISOR, EMPLOYEE, ADMIN`; TIMEKEEPING: `TIMEKEEPING, ADMIN`; PAYROLL: `PAYROLL, ACCOUNTING, ADMIN`.
  - `boolean allows(Collection<String> roleCodes)` — any match.
  - `boolean shows(Section s)` with nested `enum Section { PEOPLE, ATTENDANCE, SHIFTS, LEAVE, PAYROLL, ADMINISTRATION }` — HR: all but PAYROLL; TIMEKEEPING: ATTENDANCE, SHIFTS; PAYROLL: PAYROLL.
  - `Set<String> reportGroups()` — HR: People, Attendance, Administration; TIMEKEEPING: Attendance; PAYROLL: Payroll.
  - `static AppEdition fromProperty(String value)` — null/blank → HR (dev runs); case-insensitive name; anything else → `IllegalArgumentException("Unknown hris.app value: " + value)`.
  - `String refusal()` — "This account cannot use " + displayName() + ". Use the application for your role."

- [ ] **Step 1: Write failing `AppEditionTest`**: `fromProperty(null) == HR`; `fromProperty("payroll") == PAYROLL`; `fromProperty("x")` throws; `TIMEKEEPING.allows(List.of("ADMIN"))`; `PAYROLL.allows(List.of("ACCOUNTING"))`; `!PAYROLL.allows(List.of("SUPERVISOR"))`; `TIMEKEEPING.allows(List.of("HR","TIMEKEEPING"))`; `!HR.shows(Section.PAYROLL)`; `PAYROLL.reportGroups().equals(Set.of("Payroll"))`; `HR.refusal()` equals the exact copy.
- [ ] **Step 2: Run** `./mvnw -o -pl hris-desktop -am test -Dtest=AppEditionTest -Dsurefire.failIfNoSpecifiedTests=false`. Expected: compile failure.
- [ ] **Step 3: Implement `AppEdition`.**
- [ ] **Step 4: Wire it in.**
  - `HrisDesktopApp.start`: `edition = AppEdition.fromProperty(System.getProperty("hris.app"))` (invalid → existing configuration-error dialog path); `stage.setTitle(edition.displayName())`.
  - `onSignedIn`: if `!edition.allows(user.roles())` → `authService.logout()`, `showLogin(edition.refusal())`; check before the password-change dialog.
  - `LoginController.init` gets the app name and sets the brand title label (give it `fx:id="brandTitle"` in `login.fxml`).
  - `MainShell` constructor takes `AppEdition`; sidebar title = `displayName()`; each section is added only when `edition.shows(...)` AND the existing permission checks; Dashboard always; the "Fingerprint Scanner" placeholder only with ATTENDANCE.
  - `ReportsView` takes the edition; a report is listed only when its group is in `edition.reportGroups()` and the permission holds; `anyAvailable(user, edition)` likewise. Add the report entry `new Report("time-changes", "Attendance", "Time changes", "Every punch added or voided and every overtime approval or revocation, with who and why. Up to 93 days.", PermissionCodes.ATTENDANCE_READ, Inputs.RANGE)` after "overtime"; confirm `ReportService` builds the URL from the code (add the path if it maps codes explicitly).
- [ ] **Step 5: Run desktop tests** (`./mvnw -o -pl hris-desktop -am test`). Expected: all pass (existing 28 + new).
- [ ] **Step 6: Do not commit.**

---

### Task 5: Packaging three applications and documentation

**Files:**
- Modify: `deploy/desktop/build-desktop-package.ps1`
- Modify: `deploy/desktop/configure-workstation.ps1` (help text only: one MSI per app; may be run once per app)
- Modify: `docs/deployment/installation-guide.md`, `docs/deployment/uat-plan.md`, `docs/deployment/operations.md` (upgrade note), `README.md`, `docs/architecture.md` (short ADR-012 "Three desktop applications from one codebase")

**Interfaces:**
- Script parameter `-App HR|Timekeeping|Payroll|All` (default `All`); per app: `--name` `HRIS-HR` / `HRIS-Timekeeping` / `HRIS-Payroll` (file-safe exe/folder names), `--description` = display name, `--java-options -Dhris.app=<HR|TIMEKEEPING|PAYROLL>`, Start-menu shortcut name via `--win-menu-group "HRIS"`, upgrade UUIDs: HR keeps `6b0f3c52-8a4e-4d39-9a43-2f0d7c8e5a61`; Timekeeping `3d9a7e14-5b2c-4f86-a0d1-7c4e9b2f6a38`; Payroll `a5e8c2d7-1f4b-4e93-8b6a-2d0f7e9c4b15`. Maven build and dependency copy run once for all apps; output `hris-desktop\target\package\output\HRIS-<App>`.

- [ ] **Step 1: Update the script**; run `powershell -NoProfile -File deploy/desktop/build-desktop-package.ps1 -Type app-image -SkipTests` with `MAVEN_ARGS=-o`. Expected: three folders, each with its exe.
- [ ] **Step 2: Smoke check each image** — start each exe with a scratch `PROGRAMDATA` pointing at the test server, capture **only the HRIS window** (PrintWindow, never full screen): title and sign-in brand show the right app name. Stop only the processes started.
- [ ] **Step 3: Update docs**: installation guide (which app goes on which PC; role-to-app table; assigning the new roles after upgrade), UAT plan (new tests: B-x HR cannot edit time; Timekeeping edits time; Payroll prepares, Accounting approves; wrong app refused; time lock; time changes report; Admin opens all three), README role list and layout.
- [ ] **Step 4: Do not commit.**

---

### Task 6: Full verification

- [ ] **Step 1: Full command.** Expected: BUILD SUCCESS, 0 failures; record test counts.
- [ ] **Step 2: End-to-end on the HTTPS test backend** (scratch `start-prod.ps1`, port 18443, `hris_test`): users per role created through the API; run the existing Phase 5/6 e2e checks adjusted to the new roles; manual check: timekeeper edits → payroll submits → timekeeper refused with lock message → payroll returns to draft → edit succeeds → accounting approves; time changes report shows the edits.
- [ ] **Step 3: Stop the servers started, delete scratch secrets, report results and anything not tested.**
