-- Phase 5: overtime approval, payroll settings, government contribution and tax tables, loans and
-- recurring pay items, payroll periods and runs with their computed details, and the approval trail.
-- Amounts are numeric(14,2), rates numeric(9,6). Nothing here is seeded except the payroll settings
-- row, whose premium multipliers start at the Labor Code values and can be changed.

-- ---------------------------------------------------------------- overtime approval

-- Payroll pays overtime only up to the approved minutes of a date (and never more than the time
-- record shows). Changes are audited; finalized payrolls keep their own copy of what was paid.
CREATE TABLE overtime_approvals
(
    id               uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    employee_id      uuid         NOT NULL REFERENCES employees (id),
    work_date        date         NOT NULL,
    approved_minutes integer      NOT NULL,
    reason           varchar(300) NOT NULL,
    approved_by      uuid REFERENCES users (id),
    approved_at      timestamptz  NOT NULL,
    version          bigint       NOT NULL DEFAULT 0,
    CONSTRAINT ck_overtime_approvals_minutes CHECK (approved_minutes BETWEEN 1 AND 1440)
);
CREATE UNIQUE INDEX uk_overtime_approvals_day ON overtime_approvals (employee_id, work_date);

-- ---------------------------------------------------------------- payroll settings (one row)

CREATE TABLE payroll_settings
(
    id                        smallint PRIMARY KEY DEFAULT 1,
    -- Equivalent monthly rate factor (e.g. 261, 313 or 365); payroll cannot run until it is set.
    work_days_per_year        smallint,
    hours_per_day             numeric(4, 2) NOT NULL DEFAULT 8,
    rest_day_rate             numeric(9, 6) NOT NULL,
    special_holiday_rate      numeric(9, 6) NOT NULL,
    special_holiday_rest_rate numeric(9, 6) NOT NULL,
    regular_holiday_rate      numeric(9, 6) NOT NULL,
    regular_holiday_rest_rate numeric(9, 6) NOT NULL,
    overtime_rate             numeric(9, 6) NOT NULL,
    overtime_premium_rate     numeric(9, 6) NOT NULL,
    night_differential_rate   numeric(9, 6) NOT NULL,
    require_separate_approver boolean       NOT NULL DEFAULT false,
    version                   bigint        NOT NULL DEFAULT 0,
    updated_by                uuid REFERENCES users (id),
    updated_at                timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT ck_payroll_settings_single_row CHECK (id = 1),
    CONSTRAINT ck_payroll_settings_work_days CHECK (work_days_per_year IS NULL OR work_days_per_year BETWEEN 200 AND 366),
    CONSTRAINT ck_payroll_settings_hours CHECK (hours_per_day > 0 AND hours_per_day <= 12),
    CONSTRAINT ck_payroll_settings_rates CHECK (rest_day_rate >= 1 AND special_holiday_rate >= 1
        AND special_holiday_rest_rate >= 1 AND regular_holiday_rate >= 1 AND regular_holiday_rest_rate >= 1
        AND overtime_rate >= 1 AND overtime_premium_rate >= 1 AND night_differential_rate >= 0)
);
CREATE TRIGGER trg_payroll_settings_updated_at BEFORE UPDATE ON payroll_settings FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Labor Code premiums (Arts. 87, 93, 94; Art. 86 night shift differential of 10%).
INSERT INTO payroll_settings (id, rest_day_rate, special_holiday_rate, special_holiday_rest_rate, regular_holiday_rate,
                              regular_holiday_rest_rate, overtime_rate, overtime_premium_rate, night_differential_rate)
VALUES (1, 1.30, 1.30, 1.50, 2.00, 2.60, 1.25, 1.30, 0.10);

-- ---------------------------------------------------------------- contribution and tax tables

-- Effective-dated, one table per type and date. Entered by payroll staff from the official circulars.
-- A table is never edited: a new table closes the previous one. An unused table may be deleted.
CREATE TABLE contribution_tables
(
    id                uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    contribution_type varchar(20)  NOT NULL,
    effective_from    date         NOT NULL,
    effective_to      date,
    source            varchar(300) NOT NULL,
    created_by        uuid REFERENCES users (id),
    created_at        timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_contribution_tables_type CHECK (contribution_type IN ('SSS', 'PHILHEALTH', 'PAGIBIG')),
    CONSTRAINT ck_contribution_tables_period CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT ex_contribution_tables_no_overlap EXCLUDE USING gist (
        contribution_type WITH =,
        daterange(effective_from, effective_to, '[]') WITH &&
        )
);

-- Monthly contribution for a monthly compensation in [lower_bound, upper_bound]:
-- fixed amounts + rate x the compensation limited to [base_floor, base_ceiling].
CREATE TABLE contribution_brackets
(
    table_id       uuid           NOT NULL REFERENCES contribution_tables (id) ON DELETE CASCADE,
    line_no        smallint       NOT NULL,
    lower_bound    numeric(14, 2) NOT NULL,
    upper_bound    numeric(14, 2),
    employee_fixed numeric(14, 2) NOT NULL DEFAULT 0,
    employer_fixed numeric(14, 2) NOT NULL DEFAULT 0,
    ec_fixed       numeric(14, 2) NOT NULL DEFAULT 0,
    employee_rate  numeric(9, 6)  NOT NULL DEFAULT 0,
    employer_rate  numeric(9, 6)  NOT NULL DEFAULT 0,
    base_floor     numeric(14, 2),
    base_ceiling   numeric(14, 2),
    PRIMARY KEY (table_id, line_no),
    CONSTRAINT ck_contribution_brackets_values CHECK (lower_bound >= 0 AND (upper_bound IS NULL OR upper_bound >= lower_bound)
        AND employee_fixed >= 0 AND employer_fixed >= 0 AND ec_fixed >= 0 AND employee_rate >= 0 AND employer_rate >= 0)
);

CREATE TABLE tax_tables
(
    id             uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    pay_frequency  varchar(20)  NOT NULL,
    effective_from date         NOT NULL,
    effective_to   date,
    source         varchar(300) NOT NULL,
    created_by     uuid REFERENCES users (id),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_tax_tables_frequency CHECK (pay_frequency IN ('WEEKLY', 'SEMI_MONTHLY', 'MONTHLY')),
    CONSTRAINT ck_tax_tables_period CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT ex_tax_tables_no_overlap EXCLUDE USING gist (
        pay_frequency WITH =,
        daterange(effective_from, effective_to, '[]') WITH &&
        )
);

-- Withholding tax for taxable compensation in [lower_bound, upper_bound]:
-- base_tax + rate x (taxable - excess_over).
CREATE TABLE tax_brackets
(
    table_id    uuid           NOT NULL REFERENCES tax_tables (id) ON DELETE CASCADE,
    line_no     smallint       NOT NULL,
    lower_bound numeric(14, 2) NOT NULL,
    upper_bound numeric(14, 2),
    base_tax    numeric(14, 2) NOT NULL,
    rate        numeric(9, 6)  NOT NULL,
    excess_over numeric(14, 2) NOT NULL,
    PRIMARY KEY (table_id, line_no),
    CONSTRAINT ck_tax_brackets_values CHECK (lower_bound >= 0 AND (upper_bound IS NULL OR upper_bound >= lower_bound)
        AND base_tax >= 0 AND rate >= 0 AND rate < 1 AND excess_over >= 0)
);

-- ---------------------------------------------------------------- loans and recurring pay items

-- principal is the total to be paid back through payroll. The balance is principal less the loan
-- deductions of finalized payrolls; it is not stored.
CREATE TABLE employee_loans
(
    id             uuid PRIMARY KEY       DEFAULT gen_random_uuid(),
    employee_id    uuid           NOT NULL REFERENCES employees (id),
    loan_type      varchar(30)    NOT NULL,
    description    varchar(200)   NOT NULL,
    principal      numeric(14, 2) NOT NULL,
    amortization   numeric(14, 2) NOT NULL,
    start_date     date           NOT NULL,
    status         varchar(20)    NOT NULL,
    stop_reason    varchar(300),
    created_by     uuid REFERENCES users (id),
    created_at     timestamptz    NOT NULL DEFAULT now(),
    version        bigint         NOT NULL DEFAULT 0,
    CONSTRAINT ck_employee_loans_type CHECK (loan_type IN ('SSS_SALARY', 'SSS_CALAMITY', 'PAGIBIG_MULTI_PURPOSE',
                                                           'PAGIBIG_CALAMITY', 'COMPANY', 'OTHER')),
    CONSTRAINT ck_employee_loans_amounts CHECK (principal > 0 AND amortization > 0 AND amortization <= principal),
    CONSTRAINT ck_employee_loans_status CHECK (status IN ('ACTIVE', 'STOPPED')),
    CONSTRAINT ck_employee_loans_stop CHECK ((status = 'STOPPED') = (stop_reason IS NOT NULL))
);
CREATE INDEX ix_employee_loans_employee ON employee_loans (employee_id);

-- An allowance (earning) or deduction applied to every payroll while effective. amount is per payroll.
CREATE TABLE employee_pay_items
(
    id             uuid PRIMARY KEY       DEFAULT gen_random_uuid(),
    employee_id    uuid           NOT NULL REFERENCES employees (id),
    kind           varchar(20)    NOT NULL,
    name           varchar(100)   NOT NULL,
    amount         numeric(14, 2) NOT NULL,
    taxable        boolean        NOT NULL,
    effective_from date           NOT NULL,
    effective_to   date,
    created_by     uuid REFERENCES users (id),
    created_at     timestamptz    NOT NULL DEFAULT now(),
    version        bigint         NOT NULL DEFAULT 0,
    CONSTRAINT ck_employee_pay_items_kind CHECK (kind IN ('EARNING', 'DEDUCTION')),
    CONSTRAINT ck_employee_pay_items_amount CHECK (amount > 0),
    CONSTRAINT ck_employee_pay_items_taxable CHECK (kind = 'EARNING' OR NOT taxable),
    CONSTRAINT ck_employee_pay_items_period CHECK (effective_to IS NULL OR effective_to >= effective_from)
);
CREATE INDEX ix_employee_pay_items_employee ON employee_pay_items (employee_id);

-- ---------------------------------------------------------------- periods and runs

-- Active periods never overlap, whatever their frequency, so nobody is paid twice for a date. Each
-- period has exactly one run; cancelling the run deactivates the period so its dates can be paid by a
-- new period.
CREATE TABLE payroll_periods
(
    id                   uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    pay_frequency        varchar(20)  NOT NULL,
    start_date           date         NOT NULL,
    end_date             date         NOT NULL,
    pay_date             date         NOT NULL,
    contribution_portion varchar(20)  NOT NULL,
    active               boolean      NOT NULL DEFAULT true,
    created_by           uuid REFERENCES users (id),
    created_at           timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_payroll_periods_frequency CHECK (pay_frequency IN ('WEEKLY', 'SEMI_MONTHLY', 'MONTHLY')),
    CONSTRAINT ck_payroll_periods_dates CHECK (end_date >= start_date AND end_date - start_date < 31
        AND pay_date >= start_date),
    CONSTRAINT ck_payroll_periods_portion CHECK (contribution_portion IN ('NONE', 'HALF', 'REMAINDER')),
    CONSTRAINT ex_payroll_periods_no_overlap EXCLUDE USING gist (daterange(start_date, end_date, '[]') WITH &&)
        WHERE (active)
);

CREATE OR REPLACE FUNCTION restrict_payroll_period_update() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'payroll periods cannot be deleted' USING ERRCODE = 'restrict_violation';
    END IF;
    IF NOT (OLD.active AND NOT NEW.active)
        OR (NEW.id, NEW.pay_frequency, NEW.start_date, NEW.end_date, NEW.pay_date, NEW.contribution_portion,
            NEW.created_by, NEW.created_at)
           IS DISTINCT FROM
           (OLD.id, OLD.pay_frequency, OLD.start_date, OLD.end_date, OLD.pay_date, OLD.contribution_portion,
            OLD.created_by, OLD.created_at) THEN
        RAISE EXCEPTION 'payroll periods cannot change; only deactivating an active period is allowed'
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_payroll_periods_restrict
    BEFORE UPDATE OR DELETE ON payroll_periods
    FOR EACH ROW EXECUTE FUNCTION restrict_payroll_period_update();

CREATE TABLE payroll_runs
(
    id                uuid PRIMARY KEY       DEFAULT gen_random_uuid(),
    period_id         uuid           NOT NULL REFERENCES payroll_periods (id),
    status            varchar(20)    NOT NULL,
    -- the settings used for the last computation, kept for the record
    settings_snapshot text,
    computed_by       uuid REFERENCES users (id),
    computed_at       timestamptz,
    submitted_by      uuid REFERENCES users (id),
    submitted_at      timestamptz,
    approved_by       uuid REFERENCES users (id),
    approved_at       timestamptz,
    finalized_by      uuid REFERENCES users (id),
    finalized_at      timestamptz,
    cancelled_by      uuid REFERENCES users (id),
    cancelled_at      timestamptz,
    cancel_reason     varchar(300),
    employee_count    integer        NOT NULL DEFAULT 0,
    total_gross       numeric(14, 2) NOT NULL DEFAULT 0,
    total_deductions  numeric(14, 2) NOT NULL DEFAULT 0,
    total_net         numeric(14, 2) NOT NULL DEFAULT 0,
    total_employer    numeric(14, 2) NOT NULL DEFAULT 0,
    -- employees left out of the last computation and why, one per line
    run_warnings      text,
    created_by        uuid REFERENCES users (id),
    created_at        timestamptz    NOT NULL DEFAULT now(),
    version           bigint         NOT NULL DEFAULT 0,
    CONSTRAINT ck_payroll_runs_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'FINALIZED', 'CANCELLED')),
    CONSTRAINT ck_payroll_runs_cancel CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL)),
    CONSTRAINT ck_payroll_runs_finalized CHECK ((status = 'FINALIZED') = (finalized_at IS NOT NULL))
);
-- One run per period: a period is paid once.
CREATE UNIQUE INDEX uk_payroll_runs_period ON payroll_runs (period_id);

-- Finalized and cancelled runs never change; runs are never deleted. Status moves
-- DRAFT -> SUBMITTED -> APPROVED -> FINALIZED, SUBMITTED/APPROVED -> DRAFT (returned), DRAFT -> CANCELLED.
CREATE OR REPLACE FUNCTION restrict_payroll_run_update() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'payroll runs cannot be deleted' USING ERRCODE = 'restrict_violation';
    END IF;
    IF OLD.status IN ('FINALIZED', 'CANCELLED') THEN
        RAISE EXCEPTION 'a % payroll run cannot be changed', lower(OLD.status) USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.period_id <> OLD.period_id OR NEW.created_at <> OLD.created_at THEN
        RAISE EXCEPTION 'the period of a payroll run cannot change' USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.status <> OLD.status AND NOT (
        (OLD.status = 'DRAFT' AND NEW.status IN ('SUBMITTED', 'CANCELLED'))
            OR (OLD.status = 'SUBMITTED' AND NEW.status IN ('APPROVED', 'DRAFT'))
            OR (OLD.status = 'APPROVED' AND NEW.status IN ('FINALIZED', 'DRAFT'))) THEN
        RAISE EXCEPTION 'payroll status cannot change from % to %', OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_payroll_runs_restrict
    BEFORE UPDATE OR DELETE ON payroll_runs
    FOR EACH ROW EXECUTE FUNCTION restrict_payroll_run_update();

-- One computed pay record per employee and run, with snapshots of the facts used.
CREATE TABLE payroll_details
(
    id                     uuid PRIMARY KEY       DEFAULT gen_random_uuid(),
    run_id                 uuid           NOT NULL REFERENCES payroll_runs (id),
    employee_id            uuid           NOT NULL REFERENCES employees (id),
    employee_number        varchar(30)    NOT NULL,
    employee_name          varchar(200)   NOT NULL,
    department_name        varchar(120),
    position_title         varchar(120),
    rate_type              varchar(10)    NOT NULL,
    rate_amount            numeric(14, 2) NOT NULL,
    daily_rate             numeric(14, 6) NOT NULL,
    monthly_basis          numeric(14, 2) NOT NULL,
    days_worked            numeric(5, 1)  NOT NULL,
    days_absent            numeric(5, 1)  NOT NULL,
    late_undertime_minutes integer        NOT NULL,
    overtime_minutes       integer        NOT NULL,
    paid_leave_days        numeric(5, 1)  NOT NULL,
    unpaid_leave_days      numeric(5, 1)  NOT NULL,
    gross_pay              numeric(14, 2) NOT NULL,
    taxable_income         numeric(14, 2) NOT NULL,
    employee_contributions numeric(14, 2) NOT NULL,
    employer_contributions numeric(14, 2) NOT NULL,
    withholding_tax        numeric(14, 2) NOT NULL,
    other_deductions       numeric(14, 2) NOT NULL,
    net_pay                numeric(14, 2) NOT NULL,
    warnings               text,
    CONSTRAINT uk_payroll_details_employee UNIQUE (run_id, employee_id)
);
CREATE INDEX ix_payroll_details_employee ON payroll_details (employee_id);

-- category: EARNING (may be negative, e.g. absences), CONTRIBUTION (employee share), TAX,
-- DEDUCTION (loans and other deductions) and EMPLOYER (employer share; not deducted).
CREATE TABLE payroll_lines
(
    id                uuid PRIMARY KEY       DEFAULT gen_random_uuid(),
    detail_id         uuid           NOT NULL REFERENCES payroll_details (id) ON DELETE CASCADE,
    line_no           smallint       NOT NULL,
    category          varchar(20)    NOT NULL,
    code              varchar(40)    NOT NULL,
    label             varchar(150)   NOT NULL,
    quantity          numeric(10, 2),
    unit              varchar(10),
    amount            numeric(14, 2) NOT NULL,
    taxable           boolean        NOT NULL,
    loan_id           uuid REFERENCES employee_loans (id),
    CONSTRAINT uk_payroll_lines_order UNIQUE (detail_id, line_no),
    CONSTRAINT ck_payroll_lines_category CHECK (category IN ('EARNING', 'CONTRIBUTION', 'TAX', 'DEDUCTION', 'EMPLOYER')),
    CONSTRAINT ck_payroll_lines_unit CHECK (unit IS NULL OR unit IN ('DAYS', 'HOURS'))
);
CREATE INDEX ix_payroll_lines_loan ON payroll_lines (loan_id) WHERE loan_id IS NOT NULL;

-- Details and lines change only while their run is a draft (recomputation replaces them).
CREATE OR REPLACE FUNCTION require_draft_payroll_run() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    run_status varchar(20);
BEGIN
    IF TG_TABLE_NAME IN ('payroll_details', 'payroll_run_items') THEN
        SELECT status INTO run_status FROM payroll_runs
        WHERE id = CASE WHEN TG_OP = 'DELETE' THEN OLD.run_id ELSE NEW.run_id END;
    ELSE
        SELECT r.status INTO run_status FROM payroll_runs r JOIN payroll_details d ON d.run_id = r.id
        WHERE d.id = CASE WHEN TG_OP = 'DELETE' THEN OLD.detail_id ELSE NEW.detail_id END;
        -- a line deleted along with its detail: the detail's own delete was checked
        IF NOT FOUND AND TG_OP = 'DELETE' THEN
            RETURN OLD;
        END IF;
    END IF;
    IF run_status IS DISTINCT FROM 'DRAFT' THEN
        RAISE EXCEPTION 'payroll results can only change while the run is a draft (run is %)', run_status
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$;
CREATE TRIGGER trg_payroll_details_draft_only
    BEFORE INSERT OR UPDATE OR DELETE ON payroll_details
    FOR EACH ROW EXECUTE FUNCTION require_draft_payroll_run();
CREATE TRIGGER trg_payroll_lines_draft_only
    BEFORE INSERT OR UPDATE OR DELETE ON payroll_lines
    FOR EACH ROW EXECUTE FUNCTION require_draft_payroll_run();
CREATE TRIGGER trg_payroll_details_no_truncate
    BEFORE TRUNCATE ON payroll_details
    FOR EACH STATEMENT EXECUTE FUNCTION reject_modification();
CREATE TRIGGER trg_payroll_lines_no_truncate
    BEFORE TRUNCATE ON payroll_lines
    FOR EACH STATEMENT EXECUTE FUNCTION reject_modification();

-- One-time earnings and deductions added to a draft run (bonuses, corrections of earlier payrolls).
CREATE TABLE payroll_run_items
(
    id          uuid PRIMARY KEY       DEFAULT gen_random_uuid(),
    run_id      uuid           NOT NULL REFERENCES payroll_runs (id),
    employee_id uuid           NOT NULL REFERENCES employees (id),
    kind        varchar(20)    NOT NULL,
    label       varchar(100)   NOT NULL,
    amount      numeric(14, 2) NOT NULL,
    taxable     boolean        NOT NULL,
    reason      varchar(300)   NOT NULL,
    created_by  uuid REFERENCES users (id),
    created_at  timestamptz    NOT NULL DEFAULT now(),
    CONSTRAINT ck_payroll_run_items_kind CHECK (kind IN ('EARNING', 'DEDUCTION')),
    CONSTRAINT ck_payroll_run_items_amount CHECK (amount > 0),
    CONSTRAINT ck_payroll_run_items_taxable CHECK (kind = 'EARNING' OR NOT taxable)
);
CREATE INDEX ix_payroll_run_items_run ON payroll_run_items (run_id);
CREATE TRIGGER trg_payroll_run_items_draft_only
    BEFORE INSERT OR UPDATE OR DELETE ON payroll_run_items
    FOR EACH ROW EXECUTE FUNCTION require_draft_payroll_run();

-- The approval trail of every run. Append-only.
CREATE TABLE payroll_approvals
(
    id        uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    run_id    uuid         NOT NULL REFERENCES payroll_runs (id),
    action    varchar(20)  NOT NULL,
    note      varchar(500),
    actor     uuid REFERENCES users (id),
    acted_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_payroll_approvals_action CHECK (action IN ('CREATED', 'COMPUTED', 'SUBMITTED', 'RETURNED', 'APPROVED',
                                                             'FINALIZED', 'CANCELLED'))
);
CREATE INDEX ix_payroll_approvals_run ON payroll_approvals (run_id, acted_at);
CREATE TRIGGER trg_payroll_approvals_append_only
    BEFORE UPDATE OR DELETE ON payroll_approvals
    FOR EACH ROW EXECUTE FUNCTION reject_modification();

-- ---------------------------------------------------------------- permissions

INSERT INTO permissions (code, module, description)
VALUES ('OVERTIME_APPROVE', 'ATTENDANCE', 'Approve overtime for payroll'),
       ('PAYROLL_READ', 'PAYROLL', 'View payroll runs, pay details and payslips'),
       ('PAYROLL_PREPARE', 'PAYROLL', 'Create and compute payroll, maintain loans and pay items, submit for approval'),
       ('PAYROLL_APPROVE', 'PAYROLL', 'Approve, return and finalize payroll'),
       ('PAYROLL_SETTINGS', 'PAYROLL', 'Maintain payroll settings, contribution and tax tables');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code IN ('OVERTIME_APPROVE', 'PAYROLL_READ', 'PAYROLL_PREPARE', 'PAYROLL_APPROVE',
                                          'PAYROLL_SETTINGS')
WHERE r.code = 'ADMIN';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code IN ('OVERTIME_APPROVE', 'PAYROLL_READ', 'PAYROLL_PREPARE')
WHERE r.code = 'HR';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code IN ('PAYROLL_READ', 'PAYROLL_PREPARE', 'PAYROLL_APPROVE', 'PAYROLL_SETTINGS')
WHERE r.code = 'ACCOUNTING';
