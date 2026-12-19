# HRIS: Human Resource Information System

A client-server HRIS for a single Philippine company: a Spring Boot backend on Windows Server,
PostgreSQL, and three JavaFX desktop applications from one codebase: HRIS HR & Admin, HRIS Timekeeping
and HRIS Payroll.

**Status: Phase 7 (production deployment).** Implemented and tested, with their desktop screens:
- Authentication, sessions and the audit log.
- Departments, positions and employee records: personal data, encrypted government IDs, employment
  history, emergency contacts, compensation history and encrypted documents.
- Shifts, schedules, holidays, raw punches (Excel or CSV import, manual entry and voids) and the computed daily
  time record (DTR).
- Leave: types, filing, approval, cancellation, yearly credits, adjustments and balances. Leave shows
  in the DTR.
- Overtime approval.
- Payroll:
  - settings, and effective-dated SSS, PhilHealth, Pag-IBIG and withholding tax tables;
  - loans, and recurring allowances and deductions;
  - payroll runs with compute, submit, approve, return, finalize and cancel;
  - one-time items and the audit trail;
  - PDF payslips.
- Reports, each with a preview and Excel and PDF export:
  - employee masterlist and leave report;
  - attendance summary, daily time record, late and undertime, and overtime;
  - payroll register, payroll summary, SSS, PhilHealth and Pag-IBIG contributions, monthly payroll
    expenses, and the 13th month pay computation;
  - audit log.
- A dashboard with real figures: headcount, today's attendance, a 14-day attendance trend, the next
  payroll, six months of payroll cost, approvals waiting and recent activity. Each part shows only
  to users allowed to see its data.
- Users and roles: create accounts with a temporary password; edit, disable, enable, unlock, reset
  passwords and sign users out everywhere; change what each role may do. Nobody can grant, or take
  over, more access than they have.
- Separation of duties: Timekeeping encodes time and approves overtime; Payroll prepares payroll;
  Accounting approves it and keeps the rates and tables; HR keeps employees, leave and schedules and only
  views time. Each duty has its own desktop application. Time in a submitted payroll is locked, and a
  Time changes report lists every punch added or voided and every overtime approval, with the reason.
- Security tests: see `docs/security-testing.md`.
- Deployment (Phase 7), see `docs/deployment/`:
  - the server as a Windows service, with HTTPS from the company's CA or a self-made one;
  - nightly database backups with a second copy, a checksum and automatic cleanup;
  - restore scripts, including a restore drill;
  - a 5-minute health check that writes to the Windows event log;
  - an access log;
  - the three desktop applications packaged with their own Java runtime (MSI or app folder), with a
    per-PC server setting;
  - installation and operations guides and a user acceptance test plan.

See `docs/payroll-rules.md`. No government table is built in: import the tables from the official
circulars. Reference files to check are in `docs/reference-tables/`.

Not built yet:
- The fingerprint scanner connection. The scanner is a Live10R; it needs the
  vendor's SDK and the physical device for testing.
- Paying the 13th month: the report computes it, and it is paid as a one-time item in a payroll.
- The year-end tax adjustment (annualization) and BIR forms such as 2316 and 1604-C. These need the
  company's accountant to confirm the method first.
- Government report files in each agency's upload format (SSS R3, PhilHealth RF-1, Pag-IBIG MCRF).
  The contribution report has the same figures; the file layouts need the agencies' current
  specifications.

## Repository layout

```
hris-contracts/   shared request/response types (no framework code)
hris-backend/     Spring Boot REST API, Flyway migrations
hris-desktop/     JavaFX client
scripts/db/       development database/role creation script
deploy/server/    Windows Server install, certificate, backup, restore and health scripts
deploy/desktop/   desktop package build and workstation setup scripts
docs/             architecture, ERD, database conventions, API, biometric and payroll notes
docs/deployment/  installation, backup and recovery, operations, user acceptance test
```

## Requirements

- JDK 21 (Eclipse Temurin 21 recommended)
- PostgreSQL 16+ (developed against 18)
- Docker *or* a local `hris_test` database for integration tests
- Maven is not needed: use the included wrapper (`mvnw.cmd`)

## First-time setup (development)

1. Create the databases and logins (as the PostgreSQL superuser):
   ```
   psql -U postgres -v app_password=<choose> -v test_password=<choose> -f scripts/db/create-databases.sql
   ```
2. Set environment variables (see `.env.example`): `HRIS_DB_URL`, `HRIS_DB_USERNAME=hris_app`,
   `HRIS_DB_PASSWORD`, `HRIS_DATA_ENCRYPTION_KEY` (32 random bytes, Base64; see `.env.example`;
   **back it up offline**, without it encrypted IDs and documents cannot be read), and for the first start `HRIS_BOOTSTRAP_ADMIN_USERNAME` /
   `HRIS_BOOTSTRAP_ADMIN_PASSWORD` (at least 12 characters, including a letter and a digit).
3. Build and test:
   ```
   mvnw.cmd verify
   ```
   Without Docker, also set `HRIS_TEST_DB_URL`, `HRIS_TEST_DB_USERNAME`, `HRIS_TEST_DB_PASSWORD`.
4. Run the backend:
   ```
   mvnw.cmd -pl hris-backend spring-boot:run
   ```
   On first start it creates the administrator, who must change the password at first sign-in.
   Remove the bootstrap variables afterwards.
5. Run the desktop client (defaults to `http://localhost:8080`; override with `HRIS_SERVER_URL`):
   ```
   mvnw.cmd -pl hris-desktop -am install -DskipTests
   mvnw.cmd -pl hris-desktop javafx:run
   ```
   This opens HRIS HR & Admin. The packaged applications choose theirs with the Java option
   `-Dhris.app=HR|TIMEKEEPING|PAYROLL`, which `build-desktop-package.ps1` sets.

## Production

Follow `docs/deployment/installation-guide.md`. In short:
1. `mvnw.cmd clean verify` builds and tests the server jar.
2. `deploy\desktop\build-desktop-package.ps1 -Type msi` builds the three desktop installers. It needs
   the WiX Toolset 3.14; without WiX, use `-Type app-image`.
3. On the server:
   - `deploy\server\create-database.sql` creates the database;
   - `new-tls-certificate.ps1` creates the HTTPS certificate;
   - `install-server.ps1` installs the service, the backups and the health check.
4. On each PC, `deploy\desktop\configure-workstation.ps1` installs the application that PC needs and sets
   the server address.

Before go-live, run the user acceptance test in `docs/deployment/uat-plan.md`.
