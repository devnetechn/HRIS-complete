# Entity-Relationship Diagram

The full target model. Phases P1 to P5 exist now. The fingerprint tables are created after the scanner
model is known. Overtime is approved per date by HR (`overtime_approvals`); employees do not file
overtime requests. Column lists show keys and the columns that carry relationships or rules; see
`database-design.md` for conventions.

```mermaid
erDiagram
    %% ---------------- Security (P1)
    users ||--o{ user_roles : has
    roles ||--o{ user_roles : grants
    roles ||--o{ role_permissions : includes
    permissions ||--o{ role_permissions : in
    users ||--o{ user_sessions : opens
    users ||--o{ audit_logs : performs
    users |o--o| employees : "self-service link (P2)"

    %% ---------------- Employee (P2)
    departments ||--o{ positions : contains
    departments ||--o{ employees : employs
    positions ||--o{ employment_details : "held as"
    employees ||--|| employment_details : current
    employees ||--o{ employment_history : history
    employees ||--o{ employee_contacts : has
    employees ||--o{ employee_documents : has
    employees ||--o{ compensation_rates : "paid at (effective-dated)"
    employees |o--o{ employees : "supervisor_id"

    %% ---------------- Attendance (P3)
    shifts ||--o{ employee_schedules : "assigned via"
    employees ||--o{ employee_schedules : "follows (effective-dated)"
    employees ||--o{ attendance_punches : punches
    attendance_import_batches ||--o{ attendance_punches : imported
    attendance_punches ||--o| attendance_punch_voids : "voided by"
    holidays }o--|| holidays : "one per date"

    %% ---------------- Fingerprint scanner (after the scanner model is known)
    employees ||--o{ fingerprint_enrollments : "enrolled as"
    fingerprint_enrollments ||--o{ attendance_punches : "identifies (source BIOMETRIC)"

    %% ---------------- Overtime approval (P5)
    employees ||--o{ overtime_approvals : "approved per date"

    %% ---------------- Leave (P4)
    employees ||--o{ leave_ledger_entries : "credited/debited"
    leave_types ||--o{ leave_ledger_entries : "of type"
    employees ||--o{ leave_requests : files
    leave_types ||--o{ leave_requests : "of type"
    leave_requests ||--|{ leave_request_days : "takes"
    leave_requests ||--o{ leave_ledger_entries : "deducts/restores"

    %% ---------------- Payroll (P5)
    payroll_periods ||--o| payroll_runs : "processed by"
    payroll_runs ||--o{ payroll_details : "one per employee"
    employees ||--o{ payroll_details : "paid in"
    payroll_details ||--o{ payroll_lines : itemizes
    payroll_runs ||--o{ payroll_run_items : "one-time items"
    employees ||--o{ payroll_run_items : "receives"
    payroll_runs ||--o{ payroll_approvals : "steps"
    employees ||--o{ employee_loans : owes
    employee_loans ||--o{ payroll_lines : "repaid by"
    employees ||--o{ employee_pay_items : receives
    contribution_tables ||--|{ contribution_brackets : defines
    tax_tables ||--|{ tax_brackets : defines
```

## Key relationships and rules

| Relationship | Rule | Enforced by |
|---|---|---|
| users ↔ roles ↔ permissions | many-to-many through join tables | FKs, composite PKs |
| user_sessions → users | token stored only as a SHA-256 hash, unique | `uk_user_sessions_token` |
| audit_logs → users | append-only; users are disabled, never deleted | trigger, `ON DELETE RESTRICT` |
| employees → departments, positions | every employee belongs to one department and holds one position | FK NOT NULL (P2) |
| employees → employees (supervisor) | optional, used to route approvals | self-FK (P2) |
| compensation_rates → employees | effective-dated, no overlapping periods per employee | exclusion constraint on `daterange` (P2) |
| employee_schedules → employees, shifts | effective-dated, no overlapping periods; only closing an open row is allowed | exclusion constraint + trigger (P3) |
| attendance_punches | never updated or deleted; duplicates dropped on insert | unique (employee_id, punch_time, punch_type, source) + triggers (P3) |
| attendance_punch_voids | corrections never delete a punch; a void is a new row with a reason | PK = punch_id, append-only trigger (P3) |
| daily time record | computed from punches, schedules and holidays on request; not stored | application (P3) |
| leave balance | sum of ledger entries per employee, type and year; not stored | append-only `leave_ledger_entries` (P4) |
| leave_requests → employees | no two pending/approved leaves overlap; filed data never changes; status only moves forward | partial exclusion constraint + trigger (P4) |
| leave_ledger_entries | one yearly CREDIT per employee, type, year; a leave is deducted and restored at most once | partial unique indexes (P4) |
| payroll_runs → payroll_periods | one run per period; active periods never overlap; cancelling a draft frees its dates | unique index + exclusion constraint + triggers (P5) |
| payroll_runs | status moves only along the workflow; FINALIZED and CANCELLED rows never change; no deletes | trigger (P5) |
| payroll_details, payroll_lines, payroll_run_items | change only while the run is DRAFT; one detail per employee per run | `require_draft_payroll_run()` triggers + unique (run_id, employee_id) (P5) |
| payroll_approvals | the run's audit trail; append-only | trigger (P5) |
| contribution/tax tables | effective-dated, non-overlapping per type or frequency; tables in use cannot be deleted | exclusion constraint + application (P5) |
| overtime_approvals → employees | one per employee and date | unique (employee_id, work_date) (P5) |
| company_profile | exactly one row | `CHECK (id = 1)` |
