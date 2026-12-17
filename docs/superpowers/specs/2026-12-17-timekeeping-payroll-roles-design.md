# Timekeeping and Payroll roles (separation of duties)

Date: 2026-12-17. Status: approved by owner (roles, lock, report, three applications).

## Why

Today HR can edit time, approve overtime and prepare payroll. Accounting can prepare and approve payroll.
One person can therefore add hours and pay them out. The owner wants each step done by a different
role, as is normal in corporate payroll ("maker-checker"): the person who encodes time does not compute
pay, and the person who computes pay does not approve it or change the rates.

## Goals

- New role **Timekeeping**: the only role (besides Administrator) that changes time records and approves overtime.
- New role **Payroll**: prepares payroll only.
- **Accounting** approves and finalizes payroll and keeps the rates and contribution/tax tables. It no longer prepares.
- **HR** keeps employees, leave and schedules; it can view time records but not change them; it loses payroll.
- **Administrator** keeps every permission, unchanged.
- Time for a period cannot change once its payroll has been submitted.
- A report of every time change in a period: who, when, why.

## Non-goals

- No screen to create or edit roles. Roles stay fixed and are changed by database migration.
- Supervisor and Employee roles do not change.
- No change to how pay is computed.

## Permission matrix (after the change)

| Permission | Admin | HR | Timekeeping | Payroll | Accounting |
|---|---|---|---|---|---|
| EMPLOYEE_READ | yes | yes | yes | yes | yes |
| EMPLOYEE_SENSITIVE_READ, COMPENSATION_READ | yes | yes | - | yes | yes |
| Other EMPLOYEE_* | yes | yes | - | - | - |
| ATTENDANCE_READ | yes | yes | yes | yes | yes |
| ATTENDANCE_MANAGE (import, add, void punches) | yes | **removed** | yes | - | - |
| OVERTIME_APPROVE | yes | **removed** | yes | - | - |
| SCHEDULE_MANAGE | yes | yes | - | - | - |
| LEAVE_READ | yes | yes | yes | yes | yes |
| LEAVE_FILE, LEAVE_APPROVE, LEAVE_MANAGE | yes | yes | - | - | - |
| PAYROLL_READ | yes | **removed** | - | yes | yes |
| PAYROLL_PREPARE | yes | **removed** | - | yes | **removed** |
| PAYROLL_APPROVE | yes | - | - | - | yes |
| PAYROLL_SETTINGS (rates, SSS/PhilHealth/Pag-IBIG/tax tables) | yes | - | - | - | yes |
| Security and audit permissions | yes | - | - | - | - |

A payroll setting already exists that stops a user approving a payroll they submitted (SAME_APPROVER); it is off by
default. The migration turns it on, so Administrator cannot approve their own submission either. Accounting can still
change it in Payroll Setup (builder's call).

## Time lock after payroll

- A punch cannot be added, voided or imported, and overtime cannot be approved or revoked, for a work date
  that falls in the period of a payroll run that is SUBMITTED, APPROVED or FINALIZED.
- The server refuses with a clear message naming the run, e.g. "Time for 2026-12-01 to 2026-12-15 is locked:
  payroll is submitted. Ask Payroll to return it to draft first."
- To correct time, Payroll (or Accounting for an approved run) returns the run to draft, Timekeeping fixes the
  time, and Payroll recomputes and submits again. A finalized run stays locked; a late correction goes in the
  next payroll as an adjustment.
- A punch CSV import is all-or-nothing today; a row on a locked date becomes a row error like any other, so
  nothing is imported until those rows are removed (builder's call, keeps the existing import rule).
- A punch's date is its Manila calendar date; a punch before 12:00 also checks the previous date, so the
  out-punch of an overnight shift cannot slip past the lock (builder's call).

## Time changes report

- New report in the Reports area, for a date range: every manual punch, voided punch and overtime
  approval/revocation, with employee, work date, what changed, reason, user and time.
- PDF and Excel, like the other reports. Visible with ATTENDANCE_READ.
- Built from the audit log events already recorded (PUNCH_ADDED_MANUALLY, PUNCH_VOIDED, OVERTIME_APPROVED,
  OVERTIME_APPROVAL_REVOKED), filtered by when the change was made; no new tracking needed. Up to 93 days.

## Desktop: three separate applications

The owner wants the timekeeper and payroll staff on separate applications, each with only its own module.
Chosen approach (owner picked Option 1): one desktop codebase, packaged as three applications.

| Application | Allowed roles | Modules |
|---|---|---|
| **HRIS Timekeeping** | Timekeeping, Administrator | Dashboard, Attendance & DTR, Shifts & Holidays (view), attendance reports, time changes report |
| **HRIS Payroll** | Payroll, Accounting, Administrator | Dashboard, Payroll Runs, Loans and Allowances, Payroll Setup, payroll reports |
| **HRIS HR & Admin** | HR, Supervisor, Employee, Administrator | Dashboard, People, Attendance (view), Shifts & Holidays, Leave, people/attendance/audit reports, Administration |

- Each application has its own name, window title, sidebar title, Start-menu shortcut, installer and upgrade ID,
  so the three can be installed side by side on one PC or one per PC.
- The application is chosen by a startup setting built into each package (`hris.app`), not by the user.
- After sign-in, an account without an allowed role is signed out with: "This account cannot use HRIS Payroll.
  Use the application for your role." Administrator can open all three.
- Inside each application, menus and buttons still follow permissions (e.g. Payroll sees Prepare, Accounting sees
  Approve). The server still enforces every rule; the application split is for clarity, not the security boundary.
- Users & Roles (in HR & Admin) shows the two new roles so Administrator can assign them.
- `build-desktop-package.ps1` gets `-App hr|timekeeping|payroll|all`; the docs and UAT plan cover all three.

Rejected: separate code projects per application (shared code copied three times); one application with
role views only (not what the owner asked for).

## Upgrade notes

- One new migration (V7) adds the roles and moves the permissions. No data is deleted.
- After upgrading, existing HR users who did time or payroll work lose that access until the Administrator
  gives them the Timekeeping or Payroll role. The release note and UAT plan say this.

## Approaches considered

1. **Fixed roles by migration (chosen).** Matches how roles work today; small; fully testable.
2. Screen to build custom roles. More flexible but much larger, and makes it easy to undo the separation by mistake.
3. Keep roles, only add warnings. Does not stop one person doing every step; rejected.

## Tests

- Permission tests per role on the backend endpoints (HR/Accounting refused where removed).
- Lock tests: add/void/import/overtime refused for a submitted run's period; allowed again after return to draft.
- Report test with real-shaped test records in the test database.
- Full `clean verify`, then an end-to-end run with one user per role.

## Builder's calls (owner may change)

- Payroll gets EMPLOYEE_SENSITIVE_READ (government IDs are needed for remittance reports).
- Timekeeping gets LEAVE_READ, so it can see who is on leave, but no schedule editing.
- Schedules stay with HR.
