# API Reference

Base path `/api/v1`. JSON in and out. Authenticated calls send `Authorization: Bearer <token>`.
An optional `X-Correlation-Id` header (8–64 chars, `[A-Za-z0-9-]`) is echoed back and logged.

## Errors

Every error is an RFC 9457 problem document:

```json
{
  "type": "urn:hris:problem:validation-failed",
  "title": "Bad Request",
  "status": 400,
  "detail": "One or more fields are invalid.",
  "code": "VALIDATION_FAILED",
  "correlationId": "3f0c…",
  "errors": [{ "field": "username", "message": "must not be blank" }]
}
```

| code | status | Meaning |
|---|---|---|
| `AUTHENTICATION_REQUIRED` | 401 | No token, or the token is invalid, expired, idle or revoked |
| `INVALID_CREDENTIALS` | 401 | Login failed (also returned for locked or disabled accounts) |
| `PASSWORD_CHANGE_REQUIRED` | 403 | The user must change their password before using other endpoints |
| `ACCESS_DENIED` | 403 | Authenticated but lacks the permission |
| `VALIDATION_FAILED` | 400 | Request body failed validation; see `errors` |
| `PASSWORD_POLICY`, `PASSWORD_REUSED`, `CURRENT_PASSWORD_INCORRECT` | 422 | Password change rejected |
| `CONCURRENT_UPDATE` | 409 | Optimistic-lock conflict; reload and retry |
| `EXCEEDS_OWN_PERMISSIONS` | 422 | User administration that would grant or take over more access than the caller has |
| `INTERNAL_ERROR` | 500 | Unexpected; quote `correlationId` |

## Phase 1 endpoints

| Method | Path | Auth | Description |
|---|---|---|---|
| POST | `/auth/login` | none | `{username, password}` → `{accessToken, expiresAt, user}` |
| POST | `/auth/logout` | any | Revokes the current session. 204 |
| GET | `/auth/me` | any | Current user, roles, permissions, `passwordChangeRequired` |
| POST | `/auth/change-password` | any | `{currentPassword, newPassword}`; revokes the user's other sessions. 204 |
| GET | `/audit-logs?action=&actor=&page=&size=` | `AUDIT_READ` | Newest first; `size` ≤ 200 |
| GET | `/actuator/health` | none | Liveness (`{"status":"UP"}`) |

## Phase 2 endpoints: organization and employees

All paths are under `/api/v1`. Updates that carry a `version` return **409 `CONCURRENT_UPDATE`** when the
record changed since it was read; reload and retry. Business-rule failures return **422** with a `code`.

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/departments` | `EMPLOYEE_READ` or `ORG_MANAGE` | All departments with current employee counts |
| POST | `/departments` | `ORG_MANAGE` | `{code, name, description, active}` → 201. Code is stored upper-case |
| PUT | `/departments/{id}` | `ORG_MANAGE` | Same body plus `version`. Cannot deactivate while it has current employees (`DEPARTMENT_IN_USE`) |
| GET | `/positions?departmentId=` | `EMPLOYEE_READ` or `ORG_MANAGE` | Positions, optionally of one department |
| POST | `/positions` | `ORG_MANAGE` | `{departmentId, title, description, active}` → 201 |
| PUT | `/positions/{id}` | `ORG_MANAGE` | Plus `version`. A position cannot move to another department (`POSITION_DEPARTMENT_FIXED`) |
| GET | `/employees?query=&departmentId=&status=&page=&size=` | `EMPLOYEE_READ` | Search by name or employee number; `size` ≤ 200 |
| POST | `/employees` | `EMPLOYEE_MANAGE` (+ `COMPENSATION_MANAGE` if `initialCompensation` is sent) | Creates the employee, the HIRED history entry and optionally the starting rate. Number auto-assigned when omitted |
| GET | `/employees/{id}` | `EMPLOYEE_READ` | Detail; government IDs always masked |
| PUT | `/employees/{id}/personal` | `EMPLOYEE_MANAGE` | Personal information plus `version` |
| PUT | `/employees/{id}/government-ids` | `EMPLOYEE_MANAGE` | `{tin, sss, philhealth, pagibig}`: omitted/null keeps, `""` removes. Duplicates → 409 `DUPLICATE_GOVERNMENT_ID` |
| GET | `/employees/{id}/government-ids` | `EMPLOYEE_SENSITIVE_READ` | Full numbers. **Every call is audited** (`EMPLOYEE_GOVERNMENT_IDS_VIEWED`) |
| POST | `/employees/{id}/employment-changes` | `EMPLOYEE_MANAGE` | `{changeType, effectiveDate, departmentId, positionId, employmentType, employmentStatus, supervisorId, remarks, version}` |
| GET | `/employees/{id}/employment-history` | `EMPLOYEE_READ` | Newest first; append-only |
| GET/POST | `/employees/{id}/emergency-contacts` | read: `EMPLOYEE_READ`; write: `EMPLOYEE_MANAGE` | One primary contact per employee |
| PUT/DELETE | `/employees/{id}/emergency-contacts/{contactId}` | `EMPLOYEE_MANAGE` | |
| GET | `/employees/{id}/compensation` | `COMPENSATION_READ` | Rate history, newest first |
| POST | `/employees/{id}/compensation` | `COMPENSATION_MANAGE` | `{rateType, amount, effectiveFrom, reason}`. Closes the current rate the day before. Must start after the current rate; rates are never edited |
| GET | `/employees/{id}/documents` | `EMPLOYEE_DOCUMENT_READ` | Active (not removed) documents |
| POST | `/employees/{id}/documents` | `EMPLOYEE_DOCUMENT_MANAGE` | multipart: `file`, `documentType`, `title`. PDF/JPG/PNG/DOCX/XLSX, ≤ 20 MB, content checked against the extension |
| GET | `/employees/{id}/documents/{documentId}/content` | `EMPLOYEE_DOCUMENT_READ` | Download (audited) |
| DELETE | `/employees/{id}/documents/{documentId}` | `EMPLOYEE_DOCUMENT_MANAGE` | Hides the document; encrypted content is retained |

### Employment change rules

| Change | Required fields | Rule |
|---|---|---|
| `TRANSFER`, `PROMOTION` | `positionId` | Must differ from the current position; position and department active |
| `REGULARIZATION` | none | Employee must be active and not already regular |
| `EMPLOYMENT_TYPE_CHANGE` | `employmentType` | |
| `SUSPENSION` | `remarks` | Active employees only |
| `REINSTATEMENT` | none | Suspended or inactive employees only |
| `SEPARATION` | `employmentStatus` (RESIGNED, TERMINATED, END_OF_CONTRACT, RETIRED, DECEASED), `remarks` | Effective date = last day |
| `REHIRE` | `employmentType` (position optional) | Separated employees only; date after the separation date |
| `SUPERVISOR_CHANGE` | `supervisorId` (null removes) | No self-supervision or reporting loops; supervisor must be employed |

For all changes the effective date cannot be in the future, before the hire date, or before the latest
recorded change. A separated employee accepts only `REHIRE`.

### Role access (seeded in V3)

| Permission | ADMIN | HR | ACCOUNTING |
|---|---|---|---|
| `ORG_MANAGE`, `EMPLOYEE_MANAGE`, `COMPENSATION_MANAGE`, `EMPLOYEE_DOCUMENT_READ`, `EMPLOYEE_DOCUMENT_MANAGE` | yes | yes | no |
| `EMPLOYEE_READ`, `EMPLOYEE_SENSITIVE_READ`, `COMPENSATION_READ` | yes | yes | yes |

SUPERVISOR and EMPLOYEE roles have no employee-record access yet (self-service comes in a later phase).


## Phase 3 endpoints: schedules, holidays, punches and DTR

All paths are under `/api/v1`. Date ranges for punches and the DTR are inclusive and limited to
62 days (`INVALID_RANGE`). Punch times in requests are local company time (Asia/Manila); responses
carry UTC instants.

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/shifts` | `ATTENDANCE_READ` or `SCHEDULE_MANAGE` | All shift templates |
| POST | `/shifts` | `SCHEDULE_MANAGE` | `{code, name, startTime, endTime, breakStart, breakMinutes, graceMinutes, active}`. End ≤ start means the shift ends the next day. Max span 16 h; the break must lie inside the shift (`INVALID_SHIFT`) |
| PUT | `/shifts/{id}` | `SCHEDULE_MANAGE` | Plus `version`. Once assigned, code, times and grace are locked (`SHIFT_IN_USE`); only name and active change |
| GET | `/holidays?year=` | `ATTENDANCE_READ` or `SCHEDULE_MANAGE` | Holidays of a year |
| POST | `/holidays` | `SCHEDULE_MANAGE` | `{date, name, type}`; type `REGULAR`, `SPECIAL_NON_WORKING` or `SPECIAL_WORKING`. One per date (`DUPLICATE_HOLIDAY`) |
| PUT/DELETE | `/holidays/{id}` | `SCHEDULE_MANAGE` | Audited |
| GET | `/employees/{id}/schedules` | `ATTENDANCE_READ` or `SCHEDULE_MANAGE` | Assignment history, newest first |
| POST | `/employees/{id}/schedules` | `SCHEDULE_MANAGE` | `{shiftId, restDays, effectiveFrom, reason}`. Closes the current assignment the day before; never before the hire date or the current assignment's start (`INVALID_DATE`) |
| GET | `/employees/{id}/punches?from=&to=` | `ATTENDANCE_READ` | Raw punches including voided ones, with who recorded/voided them |
| POST | `/employees/{id}/punches` | `ATTENDANCE_MANAGE` | Manual punch `{punchTime, type, reason}`. Not in the future (`FUTURE_PUNCH`). Audited |
| POST | `/employees/{id}/punches/{punchId}/void` | `ATTENDANCE_MANAGE` | `{reason}`. The punch stays stored but stops counting. Once only (`ALREADY_VOIDED`). Audited |
| GET | `/employees/{id}/dtr?from=&to=` | `ATTENDANCE_READ` | Daily time record with per-day status and minutes, plus totals |
| POST | `/attendance/punch-imports` | `ATTENDANCE_MANAGE` | multipart `file` (CSV in UTF-8, or an Excel .xlsx/.xls whose first sheet holds the same columns; recognised by content, not name; ≤ 5 MB, ≤ 50,000 rows). All-or-nothing; returns `{committed, totalRows, inserted, duplicates, errors[{line, message}]}` |

### Punch import template

```
employee_number,date,time,type
EMP-00001,2026-03-02,07:58,IN
EMP-00001,2026-03-02,17:04,OUT
```

Columns are matched by name in any order; `type` is optional (IN, OUT or blank). Dates may be
`yyyy-MM-dd` or `M/d/yyyy`; times `H:mm`, `H:mm:ss` or `h:mm AM`. Seconds are dropped. Rows already
stored (same employee, time, type and source) are counted as duplicates and skipped.

### DTR rules

- A work date owns the punches from 4 hours before its shift start until the next date's window
  starts, so a night shift's time-out after midnight belongs to the date the shift began.
- Time-in is the first punch, time-out the last; punches less than 5 minutes after the first count as
  the same tap.
- Arriving within the grace period counts as on time; beyond it, every minute is late.
- Regular minutes are worked inside the shift less the unpaid break. Late and undertime apply only to
  ordinary work days (special working holidays included), never to rest days or non-working holidays.
- Overtime is time after the shift end; arriving early is not overtime. **Payroll will pay only
  approved overtime**; the DTR shows the time worked.
- Night minutes are between 22:00 and 06:00 (Labor Code Art. 86), split into regular and overtime.
- Statuses: `PRESENT`, `ABSENT`, `INCOMPLETE`, `REST_DAY`, `REST_DAY_WORKED`, `HOLIDAY`,
  `HOLIDAY_WORKED`, `NO_SCHEDULE`, `NOT_EMPLOYED` (outside hire/rehire to separation periods) and
  `PENDING` (the day has not ended).
- `ON_LEAVE`: a full-day approved leave on a work day without punches. A half-day leave keeps the
  normal status and minutes; `leaveCode` and `leaveDays` show it beside them. Totals add
  `paidLeaveDays` and `unpaidLeaveDays`.
- Not yet handled: overtime approval and suspension periods.

### Role access (seeded in V4)

| Permission | ADMIN | HR | ACCOUNTING |
|---|---|---|---|
| `ATTENDANCE_MANAGE`, `SCHEDULE_MANAGE` | yes | yes | no |
| `ATTENDANCE_READ` | yes | yes | yes |

SUPERVISOR and EMPLOYEE roles have no attendance access yet.

## Phase 4 endpoints: leave

All paths are under `/api/v1`. Leave is filed by HR for an employee; there is no employee
self-service yet.

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/leave-types` | `LEAVE_READ`, `LEAVE_FILE` or `LEAVE_MANAGE` | All leave types, with `inUse` |
| POST | `/leave-types` | `LEAVE_MANAGE` | `{code, name, paid, tracksBalance, countBasis, allowHalfDay, active}`. `countBasis` is `WORK_DAYS` or `CALENDAR_DAYS`. Unique code (`DUPLICATE_LEAVE_TYPE`) |
| PUT | `/leave-types/{id}` | `LEAVE_MANAGE` | Plus `version`. Once leave is filed or credited under the type, code, paid, tracksBalance and countBasis are locked (`LEAVE_TYPE_IN_USE`) |
| GET | `/leave-requests?status=&employeeId=&year=` | `LEAVE_READ` | All filters optional; at most 500 rows, newest first |
| GET | `/leave-requests/{id}` | `LEAVE_READ` | One leave with the dates it takes |
| POST | `/employees/{id}/leave-requests/preview` | `LEAVE_FILE` | Same body as filing; returns `{days, dates, available}` without saving |
| POST | `/employees/{id}/leave-requests` | `LEAVE_FILE` | `{leaveTypeId, startDate, endDate, halfDay, reason}`. Filed as `PENDING`. Audited |
| POST | `/leave-requests/{id}/approve` | `LEAVE_APPROVE` | `{note, version}`. Deducts the days (`USED` ledger entry) when the type uses credits |
| POST | `/leave-requests/{id}/reject` | `LEAVE_APPROVE` | `{note, version}`; note required (`NOTE_REQUIRED`) |
| POST | `/leave-requests/{id}/cancel` | `LEAVE_FILE` (pending) or `LEAVE_APPROVE` (approved) | `{note, version}`; note required. Cancelling approved leave restores the days (`RESTORED`) |
| GET | `/employees/{id}/leave-balances?year=` | `LEAVE_READ` | Per credit-using type: credited, used, pending, available |
| GET | `/employees/{id}/leave-ledger?year=` | `LEAVE_READ` | Credit history, newest first |
| POST | `/employees/{id}/leave-credits` | `LEAVE_MANAGE` | Adjustment `{leaveTypeId, year, days, reason}`; days positive or negative, whole or half. Cannot drop below pending leave (`NEGATIVE_BALANCE`) |
| POST | `/leave-credits/yearly` | `LEAVE_MANAGE` | `{leaveTypeId, year, days, reason}`: the yearly credit for every active or suspended employee who does not have it yet. Returns `{credited, skipped}` |

### Leave rules

- Days are counted when the leave is filed and stored with it. Work-day types skip rest days and
  regular or special non-working holidays, and need a schedule on every date (`NO_SCHEDULE`).
  Calendar-day types count every date. Every date must be inside employment (`NOT_EMPLOYED`). A range
  of only rest days or holidays is rejected (`NO_WORK_DAYS`). Maximum 366 days.
- A schedule or holiday change after filing does not recount a filed leave; cancel and file again.
- A half day (0.5) is a single date and only for types that allow it (`INVALID_HALF_DAY`).
- Credits are per calendar year, so a credit-using leave cannot cross December 31 (`CROSSES_YEAR`).
- Filing needs `available` (credits - used - pending) ≥ the days; approval needs credits - used ≥ the
  days (`INSUFFICIENT_BALANCE`). Balance changes for one employee, type and year are serialised with
  a database advisory lock.
- An employee cannot have two pending or approved leaves on the same date (`OVERLAPPING_LEAVE`;
  also an exclusion constraint).
- Status moves only forward: `PENDING` → `APPROVED`, `REJECTED` or `CANCELLED`; `APPROVED` →
  `CANCELLED`. Acting on a stale `version` returns `CONCURRENT_UPDATE`; acting on a closed leave
  returns `LEAVE_NOT_PENDING` or `LEAVE_CLOSED`.
- Nothing is seeded. Statutory types (service incentive leave, maternity, paternity, solo parent,
  VAWC, special leave for women) are created by HR with the company's credits; the service incentive
  leave's one-year service condition is applied by HR when giving credits.

### Role access (seeded in V5)

| Permission | ADMIN | HR | ACCOUNTING |
|---|---|---|---|
| `LEAVE_FILE`, `LEAVE_APPROVE`, `LEAVE_MANAGE` | yes | yes | no |
| `LEAVE_READ` | yes | yes | yes |

SUPERVISOR and EMPLOYEE roles have no leave access yet.

## Phase 5 endpoints: overtime approval and payroll

All paths are under `/api/v1`. The payroll rules are in `payroll-rules.md`.

### Overtime approval

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/employees/{id}/overtime-approvals?from=&to=` | `ATTENDANCE_READ` | Approvals in the range |
| PUT | `/employees/{id}/overtime-approvals` | `OVERTIME_APPROVE` | `{workDate, approvedMinutes, reason}`. Replaces the date's approval. Errors: `NO_OVERTIME`, `OVERTIME_EXCEEDS_RECORD`. Audited |
| DELETE | `/employees/{id}/overtime-approvals/{workDate}` | `OVERTIME_APPROVE` | Removes the approval. Audited |

The DTR day has `approvedOvertimeMinutes`: the approved time, but never more than the recorded
overtime.

### Setup

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/payroll/settings` | `PAYROLL_READ` or `PAYROLL_SETTINGS` | Work days per year (null until set), hours per day, multipliers, separate approver |
| PUT | `/payroll/settings` | `PAYROLL_SETTINGS` | Same fields plus `version`. Audited |
| GET | `/company-profile` | signed in | `{exists, registeredName, tradeName, tin, ...}` |
| PUT | `/company-profile` | `COMPANY_MANAGE` | Upsert. Audited |
| GET | `/payroll/contribution-tables` | `PAYROLL_READ` or `PAYROLL_SETTINGS` | All tables with brackets, newest first |
| POST | `/payroll/contribution-tables` | `PAYROLL_SETTINGS` | `{type, effectiveFrom, source, brackets[]}`. `type` is `SSS`, `PHILHEALTH` or `PAGIBIG`. Bracket: `{lowerBound, upperBound, employeeFixed, employerFixed, ecFixed, employeeRate, employerRate, baseFloor, baseCeiling}`. Errors: `INVALID_BRACKETS`, `TABLE_DATE_TAKEN`, `TABLE_IN_USE` |
| DELETE | `/payroll/contribution-tables/{id}` | `PAYROLL_SETTINGS` | Latest table of its type only (`TABLE_NOT_LATEST`), and only when no computed payroll uses it (`TABLE_IN_USE`) |
| GET, POST, DELETE | `/payroll/tax-tables[/{id}]` | as above | `{frequency, effectiveFrom, source, brackets[]}`. Bracket: `{lowerBound, upperBound, baseTax, rate, excessOver}` |
| GET | `/employees/{id}/loans` | `PAYROLL_READ` | Loans with `paid` and `balance`. These count finalized payrolls only |
| POST | `/employees/{id}/loans` | `PAYROLL_PREPARE` | `{loanType, description, principal, amortization, startDate}` |
| POST | `/employees/{id}/loans/{loanId}/stop` | `PAYROLL_PREPARE` | `{reason, version}` |
| GET | `/employees/{id}/pay-items` | `PAYROLL_READ` | Recurring allowances and deductions |
| POST, PUT, DELETE | `/employees/{id}/pay-items[/{itemId}]` | `PAYROLL_PREPARE` | `{kind, name, amount, taxable, effectiveFrom, effectiveTo, version}`. `kind` is `EARNING` or `DEDUCTION`. Only earnings can be taxable |

### Payroll runs (`/payroll-runs`)

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/payroll-runs?status=&from=&to=` | `PAYROLL_READ` | Runs, newest period first |
| POST | `/payroll-runs` | `PAYROLL_PREPARE` | `{frequency, startDate, endDate, payDate, contributionPortion}`. Creates a `DRAFT`. Errors: `INVALID_PERIOD`, `PERIOD_OVERLAP` |
| GET | `/payroll-runs/{id}` | `PAYROLL_READ` | Status, totals, actors and times, `warnings` (employees left out) |
| GET | `/payroll-runs/{id}/details` | `PAYROLL_READ` | The register: one row per employee, with no lines |
| GET | `/payroll-runs/{id}/details/{detailId}` | `PAYROLL_READ` | One employee's pay with its lines and warnings |
| GET | `/payroll-runs/{id}/approvals` | `PAYROLL_READ` | The audit trail of the steps |
| GET, POST | `/payroll-runs/{id}/items` | read: `PAYROLL_READ`; add: `PAYROLL_PREPARE` | One-time items: `{employeeId, kind, label, amount, taxable, reason}`. Adding an item recomputes that employee. Draft only |
| DELETE | `/payroll-runs/{id}/items/{itemId}` | `PAYROLL_PREPARE` | Draft only |
| POST | `/payroll-runs/{id}/compute` | `PAYROLL_PREPARE` | `{note, version}`. Errors: `PAYROLL_SETTINGS_REQUIRED`, `CONTRIBUTION_TABLE_MISSING`, `TAX_TABLE_MISSING` |
| POST | `/payroll-runs/{id}/submit` | `PAYROLL_PREPARE` | Recomputes, then checks `EARLIER_PAYROLL_OPEN`, `PERIOD_NOT_OVER`, `PAYROLL_EMPTY`, `NEGATIVE_NET_PAY` |
| POST | `/payroll-runs/{id}/approve` | `PAYROLL_APPROVE` | `SAME_APPROVER` when a separate approver is required |
| POST | `/payroll-runs/{id}/return` | `PAYROLL_PREPARE` or `PAYROLL_APPROVE` | Note required (`NOTE_REQUIRED`). Returning an approved run needs `PAYROLL_APPROVE` |
| POST | `/payroll-runs/{id}/finalize` | `PAYROLL_APPROVE` | `LOAN_OVERPAID` if a loan would be paid past its principal |
| POST | `/payroll-runs/{id}/cancel` | `PAYROLL_PREPARE` | Draft only. Note required. The period's dates can then be paid again |
| GET | `/payroll-runs/{id}/payslips?employeeId=` | `PAYROLL_READ` | PDF (`application/pdf`): all employees, or one. Errors: `COMPANY_PROFILE_REQUIRED`, `PAYROLL_NOT_COMPUTED`, `PAYROLL_CANCELLED`. Audited |

- Every action takes `{note, version}`. A stale `version` returns `CONCURRENT_UPDATE`.
- An action in the wrong status returns `PAYROLL_<STATUS>`, for example `PAYROLL_FINALIZED`.
- Every action is audited.

### Role access (seeded in V6)

| Permission | ADMIN | HR | ACCOUNTING |
|---|---|---|---|
| `OVERTIME_APPROVE` | yes | yes | no |
| `PAYROLL_READ`, `PAYROLL_PREPARE` | yes | yes | yes |
| `PAYROLL_APPROVE`, `PAYROLL_SETTINGS` | yes | no | yes |

## Phase 6 endpoints: users, roles, reports and dashboard

### Users and roles

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/users` | `USER_READ` | Every account with roles, status, last sign-in, active sessions and linked employee |
| GET | `/users/{id}` | `USER_READ` | One account |
| POST | `/users` | `USER_MANAGE` | `{username, displayName, email, roles, employeeId}` → 201 `{user, temporaryPassword}` |
| PUT | `/users/{id}` | `USER_MANAGE` | `{displayName, email, employeeId, version}` |
| PUT | `/users/{id}/roles` | `ROLE_MANAGE` | `{roles, version}` |
| POST | `/users/{id}/disable` | `USER_MANAGE` | `{reason, version}`; signs the user out everywhere |
| POST | `/users/{id}/enable`, `/unlock` | `USER_MANAGE` | `{reason, version}` |
| POST | `/users/{id}/reset-password` | `USER_MANAGE` | `{reason, version}` → `{user, temporaryPassword}`; signs the user out everywhere |
| POST | `/users/{id}/sign-out` | `USER_MANAGE` | `{reason, version}`; ends every session |
| GET | `/roles`, `/permissions` | `USER_READ` or `ROLE_MANAGE` | Roles with their permissions and user counts; every permission |
| PUT | `/roles/{code}/permissions` | `ROLE_MANAGE` | `{permissions}`: the role's complete permission list |

Rules:
- A temporary password is 16 characters (`xxxx-xxxx-xxxx-xxxx`). It is returned once and never logged.
  The user must change it at the next sign-in.
- A user may only create, change or act on accounts, and grant roles or permissions, that are within
  their own permissions. Otherwise: 422 `EXCEEDS_OWN_PERMISSIONS`, audited as `USER_ADMIN_DENIED`.
- `CANNOT_DISABLE_SELF`, `CANNOT_CHANGE_OWN_ADMIN`, `CANNOT_SIGN_OUT_SELF` and `USE_CHANGE_PASSWORD`
  (for a reset of your own password) protect the signed-in administrator. `LAST_ADMINISTRATOR` keeps
  one active administrator.
- The ADMIN role always has every permission (`ROLE_LOCKED`). Unknown codes give `UNKNOWN_ROLE` or
  `UNKNOWN_PERMISSION`; a taken username gives `USERNAME_TAKEN`.
- Role and permission changes apply to the user's next request.

### Reports (`/reports`)

Every report takes `format=json` (the default, for the screen), `xlsx` or `pdf`. JSON is
`{title, subtitle[], columns[{header, numeric}], rows[[text]], totals[], notes[]}`. Excel keeps numbers,
dates and times as typed cells. Each file export is audited as `REPORT_EXPORTED` with its filters.

| Path | Permission | Parameters |
|---|---|---|
| `/reports/employees` | `EMPLOYEE_READ` | `status` (`CURRENT`, an employment status, or none for all), `departmentId`. Rates only with `COMPENSATION_READ`. No government IDs |
| `/reports/leave` | `LEAVE_READ` | `from`, `to` (≤ 366 days), `status` |
| `/reports/attendance-summary` | `ATTENDANCE_READ` | `from`, `to` (≤ 93 days) |
| `/reports/dtr` | `ATTENDANCE_READ` | `employeeId`, `from`, `to` (≤ 31 days) |
| `/reports/late-undertime`, `/reports/overtime` | `ATTENDANCE_READ` | `from`, `to` (≤ 93 days) |
| `/reports/payroll-register`, `/reports/payroll-summary` | `PAYROLL_READ` | `runId`, for a computed payroll that is not cancelled. "NOT FINAL" until finalized |
| `/reports/contributions` | `PAYROLL_READ` | `month` (`yyyy-MM`), `type` (`SSS`, `PHILHEALTH`, `PAGIBIG`). ID numbers only with `EMPLOYEE_SENSITIVE_READ`, audited as `REPORT_GOVERNMENT_IDS_VIEWED` |
| `/reports/payroll-expenses` | `PAYROLL_READ` | `year` |
| `/reports/thirteenth-month` | `PAYROLL_READ` | `year` |
| `/reports/audit` | `AUDIT_READ` | `from`, `to` (≤ 366 days), `action` (part of the name), `actor` (username). At most 10,000 rows |

Errors: `INVALID_RANGE`, `RANGE_TOO_LONG`, `INVALID_FILTER`, `INVALID_FORMAT`, `PAYROLL_NOT_COMPUTED`,
`PAYROLL_CANCELLED`.

Contribution, expense and 13th month reports count only finalized payrolls, by the month the pay
period ends. The contribution report warns when a payroll of that month is not finalized yet.

### Dashboard

| Method | Path | Permission | Description |
|---|---|---|---|
| GET | `/dashboard` | any signed-in user | `{date, headcount, attendance, attendanceTrend, payroll, pending, recentActivity}` |

Each part is `null` unless the user may read its data: headcount needs `EMPLOYEE_READ`; attendance and
the 14-day trend need `ATTENDANCE_READ`; payroll needs `PAYROLL_READ`; pending leave needs
`LEAVE_APPROVE` and pending payroll approval `PAYROLL_APPROVE`; recent activity needs `AUDIT_READ`.

No new permissions or migrations in Phase 6.
