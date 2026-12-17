# HRIS Architecture

Status: Phase 5 (payroll). Last updated 2026-12-16.

## Context

A Windows desktop HRIS for one Philippine company. HR, accounting, supervisors and administrators
use it on several workstations that all connect to one server. The backend runs on an on-premises
**Windows Server**, which is also the payroll server.

## System shape

```
JavaFX desktop client (n workstations)
        │  HTTPS, JSON, bearer session token
        ▼
Spring Boot backend (Windows Server, Windows service)
        │  JDBC (Spring Data JPA / Hibernate), Flyway migrations
        ▼
PostgreSQL (same server or a dedicated DB host)

Side integrations: biometric devices (ZKTeco first), PDF (JasperReports), Excel (Apache POI)
```

The design is a **modular monolith**: one deployable backend, internally split by business domain.
Microservices are not justified for one company, and they would add distributed-transaction risk
to payroll.

## Maven modules

| Module | Contents | Depends on |
|---|---|---|
| `hris-contracts` | Request/response records and permission codes shared by client and server. No framework code. | jakarta.validation (annotations only) |
| `hris-backend` | REST API, business logic, persistence, migrations | contracts, Spring Boot 4.2 |
| `hris-desktop` | JavaFX client: views, components, API client | contracts, JavaFX 21, Jackson 3 |

The payslip template (`hris-backend/src/main/resources/reports/payslip.jrxml`) lives in the backend.
The backend compiles the template once, on first use, with the JasperReports JDT compiler, so the
server needs only a JRE. The plan's separate `hris-reports` module was not needed, because only the
backend renders reports.

## Backend package layout

Each business domain is a top-level package with the same four layers:

```
com.company.hris.<domain>/
  api/             REST controllers. Map DTO ⇄ domain, no business rules
  application/     services: transactions, workflows, authorization checks
  domain/          entities, value objects, pure calculation logic
  infrastructure/  repositories, device adapters, file/report generators
```

Domains: `security`, `audit`, `employee`, `attendance` (shifts, schedules, holidays, punches, DTR),
`biometric`, `leave`, `payroll`, `reports`, `notification`. Other domains read employee facts through
`employee.application.EmployeeDirectory`. Shared code lives in `common` and `config`.

Rules:
- A domain may call another domain's **application services**, never its repositories.
- Payroll and attendance calculations live in `domain` as plain Java with BigDecimal, so they can be
  unit-tested exhaustively without Spring or a database.
- Controllers never contain business logic, and neither do JavaFX controllers.

## Key decisions

### ADR-001 Opaque server-side session tokens instead of JWT
The server issues a 256-bit random token. Only its SHA-256 hash is stored, in `user_sessions`.
- An administrator can revoke a session immediately (disable a user, change a password, log out).
  A JWT would stay valid until it expires.
- Idle timeout (default 30 min) and absolute timeout (default 12 h) are enforced on the server.
- There is one database lookup per request. That is negligible at this scale.
- The desktop keeps the token in memory only. Closing the app ends the session on that workstation.

### ADR-002 Authorization is enforced only on the server
Permissions (`USER_READ`, `AUDIT_READ`, …) are granted to roles, and roles to users.
Endpoints use `@PreAuthorize("hasAuthority('…')")`. The client hides what the user cannot use,
but this is only for usability.

### ADR-003 Login failures look identical
Unknown user, wrong password, disabled account and locked account all return the same 401
message, and the server spends the same time on bcrypt in each case. The audit log records the real
reason for administrators to review.

### ADR-004 Append-only data is protected in the database
`audit_logs` has triggers that reject UPDATE, DELETE and TRUNCATE. The same mechanism protects
`employment_history`, `attendance_punches`, `attendance_punch_voids`, `leave_ledger_entries` and
`leave_request_days` (filed leave requests may only move their status forward), and will protect finalized
payroll rows (Phase 5). The application is not the
only guard.

### ADR-005 Time handling
- Instants are stored as `timestamptz` in UTC, and Hibernate binds in UTC.
- Business dates (work date, payroll cutoff) are resolved in `Asia/Manila` (setting `company.timezone`).
- Punches keep the source's original date-time text (`original_value`), because devices and
  spreadsheets have no timezone and their clocks drift.
- An injectable `java.time.Clock` is used everywhere, so tests control time.

### ADR-006 Money
`BigDecimal` only. Amounts are stored as `NUMERIC(14,2)` and rates as `NUMERIC(9,6)`. The rounding
rule is defined once in `payroll.domain.Money`: each pay line is rounded half-up to centavos once.
Intermediate rates keep 10 decimals.

### ADR-007 Integration tests without Docker
Testcontainers is the default. Where Docker is unavailable (the current development workstation),
tests run against a dedicated local database named by `HRIS_TEST_DB_URL`. The test harness refuses
to run unless the database name ends in `_test`, because it wipes the schema with Flyway `clean`.
Production keeps `spring.flyway.clean-disabled=true`.

### ADR-008 First administrator
There is no default password. When the `users` table is empty and
`HRIS_BOOTSTRAP_ADMIN_USERNAME`/`PASSWORD` are set, one ADMIN account is created that must change its
password at first login.

### ADR-009 Reports read tables directly, read-only
Reports join data from several domains (employees, attendance, leave, payroll, audit). Going through
each domain's services would load whole entities per row. So the `reports` package reads the tables
with read-only SQL in `@Transactional(readOnly = true)` methods, with bound parameters only. It never
writes. Values that are computed rather than stored come from the owning service: the DTR from
`DtrService`, and decryption from `FieldEncryptor`. A report is built as a typed `ReportTable`. The
same table becomes the JSON preview, an Excel workbook (Apache POI) or a PDF (a JasperReports layout
built from the columns and cached per layout). Report changes are therefore one place, not three.

### ADR-010 No escalation through user administration
`USER_MANAGE` and `ROLE_MANAGE` are powerful. To keep them from becoming a path to full control, a
user may only manage accounts whose permissions are all within their own, and may only grant roles
and permissions they hold. With the default roles only an administrator has these permissions. The
rule matters when an administrator delegates user management to HR.

## Security baseline (Phase 1)

| Concern | Implementation |
|---|---|
| Password storage | BCrypt, cost 12 |
| Password policy | ≥12 chars, a letter and a digit, not the username, not trivially repeated |
| Lockout | 5 failures → locked 15 min (configurable) |
| Transport | HTTPS required in the `prod` profile (PKCS#12 keystore); HSTS header |
| Input | Bean Validation on all request bodies; JPA parameter binding only |
| Errors | RFC 9457 problem documents with a stable `code` and `correlationId`; no stack traces |
| Audit | Login success/failure, lockout, logout, password change, admin bootstrap |
| Secrets | Never in code or Git. Development: environment variables (`.env.example`). Server: `C:\HRIS\config\hris.properties`, readable only by Administrators, SYSTEM and the service account |
| Endpoint rules | Every controller method has `@PreAuthorize` (checked by a test); see `docs/security-testing.md` |
| Exports | Every Excel and PDF report export is audited with its filters |

## Deployment (Phase 7)

How to install and run it: `docs/deployment/`. What was built:

- **Backend.** The Spring Boot jar runs as the Windows service `hris-backend`:
  - WinSW 2.12 is the service wrapper. The service starts after PostgreSQL and restarts after a crash.
  - It runs as the virtual account `NT SERVICE\hris-backend`.
  - It uses the `prod` profile: HTTPS only, TLS 1.2 or 1.3.
  - All settings are in one file, `C:\HRIS\config\hris.properties`, loaded with
    `--spring.config.import`. Only Administrators, SYSTEM and the service can read it.
- **Certificates.** Either the company's own certificate (`.pfx`), or a small HRIS CA made by
  `new-tls-certificate.ps1` with `keytool`:
  - EC P-384 CA, valid 10 years; EC P-256 server certificate, valid 825 days;
  - the server certificate lists every name and IP that the workstations use;
  - the CA key is kept offline.
- **Database.** PostgreSQL 18 on the same server, reachable only from localhost:
  - nightly `pg_dump`, plus a copy to a second place; 14 daily and 12 monthly backups are kept;
  - each backup gets a SHA-256 checksum and a read-back check;
  - a monthly restore drill, run by script.
- **Desktop.** `jpackage` makes either an MSI (needs WiX 3.14) or an app folder, each with a
  bundled Java runtime. The server URL and truststore are read in this order:
  1. a JVM system property;
  2. an environment variable;
  3. `%APPDATA%\HRIS\client.properties`;
  4. `%PROGRAMDATA%\HRIS\client.properties`, written once per PC by `configure-workstation.ps1`.
- **Monitoring.** A scheduled task runs every 5 minutes. It checks `/actuator/health`, the age of
  the newest backup, and the certificate's expiry date. When a problem starts or ends, it writes
  once to the Windows event log (source HRIS). The access log records request paths only, never
  query strings.

### ADR-011 Nightly logical backups, without WAL archiving

Phase 1 planned continuous WAL archiving. Instead, Phase 7 ships nightly `pg_dump` backups, with
an extra on-demand backup after each payroll.

**Why:**

- The database is small: thousands of rows per pay period, not millions.
- Data entry is concentrated in office hours and can be re-entered from source documents.
- A dump can be restored with one script and checked with a row-count drill.
- WAL archiving and point-in-time recovery need extra disk, a base-backup routine and a more
  complex restore. A small IT team would rarely practise that restore.

**Cost:** up to one working day of entries can be lost.

**Revisit** if the company decides that this is too much. The backup scripts would stay; WAL
archiving would be added beside them.

### ADR-012 Separate duties, three desktop applications from one codebase

Time and payroll are split into maker-checker roles (migration V7): **Timekeeping** encodes time and
approves overtime, **Payroll** prepares payroll, **Accounting** approves and finalizes it and keeps the
rates and tables. HR no longer edits time or touches payroll. `require_separate_approver` is on, so
whoever submits a payroll cannot approve it.

Time is locked once a payroll that contains the employee is submitted, approved or finalized
(`TimeLock`). A punch before noon also checks the previous day, so an overnight shift's out-punch
cannot slip past the lock. The Time changes report reads the punch and overtime events from the
audit log.

The desktop is packaged three times: HRIS HR & Admin, HRIS Timekeeping and HRIS Payroll. The
`hris.app` Java option chooses the application; it shows only its own modules and lets in only its
own roles (Administrator opens all three).

**Why:** each PC carries only the work done there, and one person cannot add hours and pay them out.

**Not a security boundary:** the application split is for clarity. The server checks every permission,
whichever application sends the request.

**Rejected:** separate code projects per application (shared code copied three times); one application
with role-based views only (not what the owner asked for).
