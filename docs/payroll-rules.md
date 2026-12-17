# Payroll Rules

Status: implemented and tested in Phase 5 (2026-12-16).

> **Before the first real payroll:**
> 1. The company's accountant or CPA checks every table and setting against the current official
>    issuances (SSS, PhilHealth, Pag-IBIG, BIR, DOLE).
> 2. Run the system in parallel with the existing payroll for at least two cutoffs and compare the
>    results line by line.
>
> No table is built into the system. The files in `docs/reference-tables/` are a starting point to
> check, not production configuration.

## Where the rules live

| Rule | Where | Who changes it |
|---|---|---|
| Work days per year, hours per day, premium multipliers, separate approver | Payroll Setup > Settings (`payroll_settings`) | `PAYROLL_SETTINGS` |
| SSS, PhilHealth and Pag-IBIG tables | Payroll Setup > Contribution tables (effective-dated) | `PAYROLL_SETTINGS` |
| Withholding tax tables, one per pay frequency | Payroll Setup > Withholding tax tables (effective-dated) | `PAYROLL_SETTINGS` |
| Holidays | Shifts & Holidays (Phase 3) | `SCHEDULE_MANAGE` |
| Rates of pay | Employee > Compensation (Phase 2, effective-dated) | `EMPLOYEE_MANAGE` |
| Loans, recurring allowances and deductions | Loans and Allowances | `PAYROLL_PREPARE` |
| Overtime approval | Attendance & DTR | `OVERTIME_APPROVE` |
| Company name, address and TIN on payslips | Payroll Setup > Company profile | `COMPANY_MANAGE` |

The computation is pure Java in `payroll.domain.PayCalculator`: no Spring, no database. It has its own
unit tests (`PayCalculatorTest`). Controllers and the desktop client do no payroll arithmetic.

## Money

- `BigDecimal` only. Amounts are `NUMERIC(14,2)`. Rates and multipliers are `NUMERIC(9,6)` or finer.
- Intermediate rates (daily, hourly, per minute) keep 10 decimals.
- Each pay line is rounded once, half-up to centavos, after its days are added up. Totals are sums of
  rounded lines.

## Rates

- Daily rate D:
  - monthly rate x 12 / work days per year;
  - or the daily rate;
  - or the hourly rate x hours per day.
- Hourly rate H = D / hours per day.
- Monthly basis for contributions: the monthly rate, or D x work days per year / 12.
- **The rate used** is the one in effect on the employee's last employed day in the period. If the rate
  changed inside the period, the payroll shows a warning. Correct the difference with a one-time item.
- **Work days per year has no default.** Payroll is refused (`PAYROLL_SETTINGS_REQUIRED`) until
  someone enters the company's factor: 261, 313, 365 or another number.

## Earnings

### Monthly-rated employees employed for the whole period

- Basic pay is the period's share of the monthly rate: half (semi-monthly), all (monthly) or 12/52
  (weekly). It covers holidays on work days.
- Deductions from basic pay, applied in this order: late and undertime (H/60 a minute), then leave
  without pay (D a day), then absences (D a day).
- These deductions never exceed the basic pay.

### Daily- and hourly-rated employees, and monthly-rated employees hired or separated in the period

- D for each work day worked, less late and undertime.
- D for each paid leave day.
- D for each regular holiday on a work day, even when it is not worked.
- Special days that are not worked are unpaid.

### Everyone

- **Rest day or holiday worked:** H x the day's multiplier. Monthly-rated employees already get paid
  for a holiday on a work day, so for working it they get only the premium (multiplier - 1).
- **Overtime:** only approved overtime is paid.
  - Ordinary day: H x the overtime rate.
  - Rest day or holiday: H x the day's multiplier x the overtime premium.
  - Approved overtime never exceeds the overtime in the time record. The approver may approve less.
- **Night differential:** the night differential rate x the pay for each minute between 22:00 and
  06:00.
- **Half-day leave:** excuses up to half a day of late, undertime or absence.

Default multipliers are from the Labor Code. You can change them in Settings:

| Day | Multiplier |
|---|---|
| Rest day | 1.30 |
| Special day | 1.30 |
| Special day on rest day | 1.50 |
| Regular holiday | 2.00 |
| Regular holiday on rest day | 2.60 |
| Overtime, ordinary day | 1.25 |
| Overtime premium on rest day or holiday | 1.30 |
| Night differential | 0.10 |

## Government contributions

- **Brackets.** Each bracket gives fixed monthly amounts (employee, employer, EC) plus rates on the
  monthly basis. The basis is held between the bracket's base floor and base ceiling.
  - SSS uses the fixed amounts.
  - PhilHealth uses a rate with a floor and a ceiling.
  - Pag-IBIG uses rates with a ceiling.
- **Which table applies.** The one in effect on the period's end date.
- **When a payroll is created, choose how much of the month to deduct:**
  - `HALF`: half the month's amount. Usually the first semi-monthly cutoff.
  - `REMAINDER`: what the month still lacks after the finalized payrolls of the same month. Usually
    the last cutoff, or a monthly payroll.
  - `NONE`: no contributions.
- **No earnings, no contributions.** If an employee has no earnings in the period, nothing is
  deducted, and the payroll shows a warning.
- **Employer and EC shares** are shown on the register and the payslip. They are never deducted from
  the employee.

## Withholding tax

- Taxable income = taxable earnings - employee contributions.
- Tax = base tax + rate x (taxable income - excess over). Use the bracket for the payroll's pay
  frequency, from the table in effect on the period's end date.
- Allowances and one-time items are taxable only when they are marked taxable. Rice allowance and other
  de minimis benefits are normally not taxable.
- **Not built:** the year-end tax adjustment (annualization), the tax-exempt ceiling for 13th month pay
  and other benefits, and the BIR 2316 and 1604-C forms. Until they are built, handle them outside the
  system with the accountant.

## 13th month pay (report only)

- The **13th month pay** report computes, for each employee, basic salary earned in the year / 12
  (Presidential Decree 851).
- **Basic salary** = the `BASIC` and `PAID_LEAVE` lines, plus the negative `ABSENCES`,
  `LATE_UNDERTIME` and `UNPAID_LEAVE` lines, of finalized payrolls whose period ends in that year.
- It leaves out overtime, premiums, night differential, holiday pay, allowances and one-time items.
  The rules exclude these from basic salary. Holiday pay for days not worked is left out to be safe;
  some companies include it. Ask the accountant.
- The system does not pay it by itself. Pay it as a one-time earning in a payroll, marked taxable
  only for the part above the exempt ceiling the accountant confirms.

## Government contribution report

- One report per agency and month: SSS (employee share, employer share and EC), PhilHealth or
  Pag-IBIG.
- It comes from finalized payrolls whose period ends in that month. It warns when a payroll of the
  month is still open.
- ID numbers show only for users with `EMPLOYEE_SENSITIVE_READ`, and each viewing is audited.
  "MISSING" means the employee has no number on file, which must be fixed before remitting.
- Check the totals against the agency's contribution list or portal before paying. The upload files
  in each agency's format (SSS R3, PhilHealth RF-1, Pag-IBIG MCRF) are not built.

## Loans, allowances and one-time items

- **Loans:**
  - A loan deducts its amortization from each payroll whose period ends on or after its start date.
    When the balance is smaller than the amortization, the payroll deducts the balance.
  - The balance counts finalized payrolls only. Finalizing is refused (`LOAN_OVERPAID`) if it would
    pay a loan beyond its principal.
  - A stopped loan, for example one paid outside payroll, is no longer deducted. The reason for the
    stop is kept.
- **Recurring allowances and deductions:** applied in full to every payroll whose period overlaps
  their dates.
- **One-time items:** added to a draft payroll for one employee, with a reason. Use them for bonuses
  and for corrections of earlier, finalized payrolls. Adding or removing an item recomputes only that
  employee.

## Who is in a payroll

- Everyone employed for at least one day of the period, plus anyone who has a one-time item in the
  payroll.
- An employee without a compensation rate is left out. The payroll names them at the top.
- **Warnings per employee** (they do not stop the payroll):
  - days with one punch only (counted as absent);
  - days without a schedule;
  - days not over yet;
  - unapproved overtime;
  - a rate change in the period;
  - a partial period;
  - deductions limited to the basic pay;
  - no earnings;
  - negative net pay.

## Workflow and approval

```
DRAFT --submit--> SUBMITTED --approve--> APPROVED --finalize--> FINALIZED
  |  <--return (reason)--+                  |
  |  <--------------return (reason)---------+
  +--cancel (reason)--> CANCELLED
```

**Draft, compute and submit**

- Only a draft can be computed or changed.
- Computing again replaces the draft's results.
- Submitting computes the payroll again first, so the approver sees current figures.
- Submitting is refused when:
  - an earlier payroll is still open (`EARLIER_PAYROLL_OPEN`);
  - the period has not ended (`PERIOD_NOT_OVER`);
  - nobody is in the payroll (`PAYROLL_EMPTY`);
  - anyone's net pay is negative (`NEGATIVE_NET_PAY`).

**Approve and finalize**

| Step | Permission |
|---|---|
| Approve | `PAYROLL_APPROVE` |
| Finalize | `PAYROLL_APPROVE` |
| Return a submitted payroll to draft | `PAYROLL_PREPARE` or `PAYROLL_APPROVE` |
| Return an approved payroll to draft | `PAYROLL_APPROVE` |

- With "separate approver" turned on, the user who submitted a payroll cannot approve it
  (`SAME_APPROVER`).
- Returning a payroll to draft needs a reason.

**Finalized and cancelled payrolls**

- A finalized payroll never changes. The database enforces this with triggers on the run, its
  details and its lines. Fix mistakes with one-time items in a later payroll.
- Only a draft can be cancelled, and cancelling needs a reason. A cancelled payroll stays on record,
  and a new payroll can pay its dates.

**Periods**

- Allowed period lengths:
  - weekly: 7 days;
  - semi-monthly: 13 to 16 days;
  - monthly: 28 to 31 days.
- The pay date is between the first day of the period and 31 days after its last day.
- Active periods cannot overlap (`PERIOD_OVERLAP`, also an exclusion constraint). This prevents
  paying the same days twice.

**Audit trail**

- Every step (created, computed, submitted, returned, approved, finalized, cancelled) is kept with
  the user, the time and the note. The trail is in `payroll_approvals`, which is append-only.
- Each step is also written to the audit log.
- Each run stores the settings snapshot that it used.

## Tables can only change safely

- **Valid brackets** (`INVALID_BRACKETS`):
  - the first bracket starts at 0;
  - each next bracket starts one centavo after the last one ends;
  - only the last bracket has no upper bound.
- **Adding a table** closes the table before it on the day before the new one starts.
- **Deleting a table:**
  - only the latest table of a kind can be deleted (`TABLE_NOT_LATEST`);
  - a table that a computed payroll uses cannot be deleted (`TABLE_IN_USE`);
  - deleting the latest table reopens the one before it.

## Payslips

- PDF, one page per employee, made with JasperReports in the backend (`reports/payslip.jrxml`).
- **Contents:**
  - company name, address and TIN;
  - pay period and pay date;
  - employee, department, position, rate and attendance;
  - earnings and deductions with quantities;
  - gross pay, total deductions and net pay;
  - the employer share.
- Payslips need the company profile (`COMPANY_PROFILE_REQUIRED`).
- Payslips of a payroll that is not finalized are marked "not final".
- Each generation is audited (`PAYSLIPS_GENERATED`).

## Reference tables (`docs/reference-tables/`)

| File | Content |
|---|---|
| `sss-2025.csv` | SSS 2025: MSC 5,000 to 35,000 in steps of 500; employee 5%, employer 10%; EC 10 below MSC 15,000 and 30 from 15,000 |
| `philhealth-2025.csv` | 5% of the basis, split equally; floor 10,000, ceiling 100,000 |
| `pagibig-2024.csv` | Employee 1% up to 1,500 and 2% above; employer 2%; fund salary up to 10,000 |
| `tax-weekly-2023.csv`, `tax-semi-monthly-2023.csv`, `tax-monthly-2023.csv` | BIR withholding tax tables from January 1, 2023 (TRAIN law) |

To use these files:

1. Check each file against the current circular.
2. Import the file in Payroll Setup with "Add table from CSV", and enter the circular as the source.

The end-to-end check imported these files and computed a payroll with them. Its tax and contribution
figures were checked by hand. The check does not prove that the files match the current law.
