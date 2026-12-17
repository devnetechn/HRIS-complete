# User acceptance test (UAT)

The people who will use HRIS run these tests on the real server, from their own PCs, before
the company uses HRIS for real payroll. HRIS goes live only after every test is marked
**Pass** and the sign-off table at the end is signed.

## How to run the UAT

- **Where:** on the production server, after the installation guide is complete, and before
  go-live.
- **Data:** use real employees and real attendance for one past pay period, so the results can
  be compared with the payroll the company already paid for that period. Do not make up
  employees.
- **After the UAT:** the records entered during the UAT are test records, so they must not stay
  in the live system. The IT administrator:
  1. takes a backup labelled `uat` and keeps it as evidence;
  2. replaces the database with an empty one: drop and create `hris` again with
     `create-database.sql`;
  3. restarts HRIS. The encryption key stays the same.

  HR then enters the real data for go-live.
- **Who:**
  - an HR officer (role Human Resources, application HRIS HR & Admin);
  - a timekeeper (role Timekeeping, application HRIS Timekeeping);
  - a payroll officer (role Payroll, application HRIS Payroll);
  - an accountant (role Accounting, application HRIS Payroll);
  - the HRIS administrator (role Admin);
  - the IT administrator, for the A tests.
- **Mark each test** Pass or Fail. For a Fail, write what happened and the time. The developer
  needs the time to find the log lines.
- **The reference:** the payroll that the company already computed for the chosen period, and
  the payslips that it already issued.

## A. Installation and operations (IT administrator)

| # | Test | Expected result | Pass / Fail |
|---|---|---|---|
| A-1 | Restart the server. Wait 3 minutes, then start HRIS HR & Admin on a PC. | HRIS starts by itself after a restart; sign-in works. | |
| A-2 | On a PC, start each installed application. | Each shows its own name (HRIS HR & Admin, HRIS Timekeeping, HRIS Payroll). The sign-in screen shows `https://<server>:8443`, with no "unencrypted connection" warning. | |
| A-3 | From a PC, open `http://<server>:8443/` (plain HTTP) in a browser. | No HRIS data is shown (error 400). Only HTTPS works. | |
| A-4 | Next morning, open `C:\HRIS\backups`. | A backup from 01:30 exists, with a `.sha256` file, and a copy is in the second place. | |
| A-5 | Run the restore drill (backup-and-recovery.md, section 2). | `Restore drill PASSED`. | |
| A-6 | Stop the service. Wait 10 minutes. | Event 1001 "does not answer" is in the Application log. After the service starts again, event 1000 "resolved" is there. | |
| A-7 | On a workstation, sign in as an HR user, and try to open `C:\HRIS\config` on the server over the network. | Access denied. | |
| A-8 | Check that the encryption key envelope is in the safe and that the backups are not in the same place. | Confirmed by the data protection officer. | |

## B. Sign-in and accounts (HRIS administrator)

| # | Test | Expected result | Pass / Fail |
|---|---|---|---|
| B-1 | Create an account for the HR officer with the role Human Resources. | A temporary password is shown once. | |
| B-2 | The HR officer signs in with it. | HRIS asks for a new password, then opens. | |
| B-3 | Type a wrong password 5 times. | The account is locked. The admin can unlock it in Users & Roles. | |
| B-4 | The HR officer opens the menu of HRIS HR & Admin, then an employee's Attendance & DTR. | Employees, attendance, leave and schedules are there; Payroll and Users & Roles are not. The DTR shows, but there is no button to add or void a punch or approve overtime. | |
| B-5 | Disable the account while the officer is signed in. | Their next action fails and they are signed out. | |
| B-6 | Open the Audit Log. | B-1 to B-5 are all there with user, time and PC address. | |
| B-7 | Create accounts for the timekeeper (Timekeeping), payroll officer (Payroll) and accountant (Accounting). Each signs in to their own application. | Each opens and shows only its modules: Timekeeping shows time and attendance reports; Payroll shows payroll runs, loans, setup and payroll reports. | |
| B-8 | The HR officer signs in to HRIS Payroll; the timekeeper signs in to HRIS Payroll; the payroll officer signs in to HRIS Timekeeping. | Each is refused: "This account cannot use HRIS ... Use the application for your role." | |
| B-9 | The HRIS administrator signs in to each of the three applications. | All three open. | |

## C. Employees (HR officer)

| # | Test | Expected result | Pass / Fail |
|---|---|---|---|
| C-1 | Create the departments and positions. Enter 3 real employees with their government IDs and a monthly rate. | Saved. On the employee record, the IDs are masked (only the last digits are shown) until "Show full numbers" is clicked. | |
| C-2 | An account without "View full government ID numbers" opens an employee. | Only the masked IDs are shown. | |
| C-3 | Upload a document (for example a scanned contract) and download it again. | The downloaded file is the same as the original. | |
| C-4 | Record a salary increase with an effective date. | The compensation history shows both rates. | |

## D. Attendance and leave (HR officer and timekeeper)

| # | Test | Expected result | Pass / Fail |
|---|---|---|---|
| D-1 | HR officer: create the shift and the schedules. Add the holidays of the test period. | Saved. | |
| D-2 | Timekeeper: import the real punches of the test period (an Excel or CSV file), or enter them. | The import reports the rows; a second import of the same file adds no duplicates. | |
| D-3 | Open the DTR of each employee. | Days, late minutes, undertime and absences match the paper or old-system DTR. | |
| D-4 | HR officer: file and approve a leave inside the period. | The DTR shows the leave day; the balance goes down. | |
| D-5 | Timekeeper: add one missing punch with a reason, and approve the overtime of one day. | The DTR shows the punch and the approved overtime. | |
| D-6 | Open the Time changes report for today. | D-5's punch and overtime approval are there, with the timekeeper's username and the reasons. | |

## E. Payroll (payroll officer and accountant)

| # | Test | Expected result | Pass / Fail |
|---|---|---|---|
| E-1 | Accountant: check the SSS, PhilHealth, Pag-IBIG and tax tables against the circulars. | The accountant confirms every table. | |
| E-2 | Payroll officer: create and compute the payroll of the test period. | Each employee's gross pay, contributions, tax and net pay match the reference payroll, to the centavo; or every difference is explained. | |
| E-3 | Payroll officer: submit it. Then the timekeeper tries to add a punch inside the period. | The punch is refused: "Time for ... is locked: payroll is submitted. Ask Payroll to return it to draft first." | |
| E-4 | The payroll officer tries to approve the payroll; then the accountant approves and finalizes it. | The payroll officer has no Approve button. The accountant's approval works. The status changes are in the payroll's history and the audit log. A finalized payroll cannot be changed. | |
| E-5 | Print the payslips (PDF). | The figures match E-2; the layout is acceptable. | |
| E-6 | Open the payroll register and the SSS, PhilHealth and Pag-IBIG contribution reports, and export them to Excel and PDF. | The totals match E-2. The files open in Excel and in a PDF reader. | |

## F. Reports and dashboard (HR officer and accountant)

| # | Test | Expected result | Pass / Fail |
|---|---|---|---|
| F-1 | Open the dashboard. | The numbers (employees, present today, next payroll) match the data entered. | |
| F-2 | Export the employee masterlist, attendance summary and leave report. | The figures match the data entered. Government ID numbers are not in the masterlist. | |
| F-3 | Create an account with only the Supervisor role and sign in with it. | No reports, no employee data and no payroll are shown. Disable the account afterwards. | |

## G. Performance (everyone, at the same time)

| # | Test | Expected result | Pass / Fail |
|---|---|---|---|
| G-1 | All UAT users work at the same time for 15 minutes. | Screens open within 3 seconds. Payroll compute for all employees finishes within 1 minute. | |

## Sign-off

By signing, I confirm that the tests of my area passed and that HRIS may be used for real data.

| Area | Name | Role | Signature | Date |
|---|---|---|---|---|
| A. Installation and operations | | IT administrator | | |
| B. Sign-in and accounts | | HRIS administrator | | |
| C, D. Employees, attendance, leave | | HR manager | | |
| E. Payroll | | Accounting manager | | |
| F, G. Reports, performance | | HR manager | | |
| Data privacy | | Data protection officer | | |
| Go-live approved | | Management | | |
