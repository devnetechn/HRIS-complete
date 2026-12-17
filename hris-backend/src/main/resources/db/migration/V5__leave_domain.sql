-- Phase 4: leave types, leave requests and the leave credit ledger.
-- Balances are not stored: a balance is the sum of the ledger entries for an employee, type and year.

-- ---------------------------------------------------------------- leave types

-- Nothing is seeded: the company decides its leave types and credits (statutory ones included).
CREATE TABLE leave_types
(
    id             uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    code           varchar(20)  NOT NULL,
    name           varchar(120) NOT NULL,
    paid           boolean      NOT NULL,
    tracks_balance boolean      NOT NULL,
    count_basis    varchar(20)  NOT NULL,
    allow_half_day boolean      NOT NULL DEFAULT false,
    active         boolean      NOT NULL DEFAULT true,
    version        bigint       NOT NULL DEFAULT 0,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_leave_types_code_format CHECK (code ~ '^[A-Z0-9_-]+$'),
    CONSTRAINT ck_leave_types_count_basis CHECK (count_basis IN ('WORK_DAYS', 'CALENDAR_DAYS'))
);
CREATE UNIQUE INDEX uk_leave_types_code ON leave_types (code);
CREATE TRIGGER trg_leave_types_updated_at BEFORE UPDATE ON leave_types FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------------------------------------------------------------- leave requests

CREATE TABLE leave_requests
(
    id             uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    employee_id    uuid         NOT NULL REFERENCES employees (id),
    leave_type_id  uuid         NOT NULL REFERENCES leave_types (id),
    start_date     date         NOT NULL,
    end_date       date         NOT NULL,
    half_day       boolean      NOT NULL DEFAULT false,
    days           numeric(5, 1) NOT NULL,
    reason         varchar(500) NOT NULL,
    status         varchar(20)  NOT NULL,
    filed_by       uuid REFERENCES users (id),
    filed_at       timestamptz  NOT NULL,
    decided_by     uuid REFERENCES users (id),
    decided_at     timestamptz,
    decision_note  varchar(500),
    cancelled_by   uuid REFERENCES users (id),
    cancelled_at   timestamptz,
    cancel_reason  varchar(500),
    version        bigint       NOT NULL DEFAULT 0,
    CONSTRAINT ck_leave_requests_period CHECK (end_date >= start_date),
    CONSTRAINT ck_leave_requests_half_day CHECK (NOT half_day OR (start_date = end_date AND days = 0.5)),
    CONSTRAINT ck_leave_requests_days CHECK (days > 0),
    CONSTRAINT ck_leave_requests_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    -- A cancelled leave keeps its approval when it was approved before cancelling.
    CONSTRAINT ck_leave_requests_decision CHECK (
        (status = 'PENDING' AND decided_at IS NULL)
            OR (status IN ('APPROVED', 'REJECTED') AND decided_at IS NOT NULL)
            OR status = 'CANCELLED'),
    CONSTRAINT ck_leave_requests_rejection_note CHECK (status <> 'REJECTED' OR decision_note IS NOT NULL),
    CONSTRAINT ck_leave_requests_cancellation CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL)
        AND (cancelled_at IS NULL OR cancel_reason IS NOT NULL)),
    -- An employee cannot have two live (pending or approved) leaves on the same date.
    CONSTRAINT ex_leave_requests_no_overlap EXCLUDE USING gist (
        employee_id WITH =,
        daterange(start_date, end_date, '[]') WITH &&
        ) WHERE (status IN ('PENDING', 'APPROVED'))
);
CREATE INDEX ix_leave_requests_employee ON leave_requests (employee_id, start_date DESC);
CREATE INDEX ix_leave_requests_status ON leave_requests (status, start_date DESC);

-- What was filed never changes. Only the decision moves forward:
-- PENDING -> APPROVED | REJECTED | CANCELLED, APPROVED -> CANCELLED. Requests are never deleted.
CREATE OR REPLACE FUNCTION restrict_leave_request_update() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'leave_requests rows cannot be deleted' USING ERRCODE = 'restrict_violation';
    END IF;
    IF (NEW.id, NEW.employee_id, NEW.leave_type_id, NEW.start_date, NEW.end_date, NEW.half_day, NEW.days,
        NEW.reason, NEW.filed_by, NEW.filed_at)
        IS DISTINCT FROM
       (OLD.id, OLD.employee_id, OLD.leave_type_id, OLD.start_date, OLD.end_date, OLD.half_day, OLD.days,
        OLD.reason, OLD.filed_by, OLD.filed_at) THEN
        RAISE EXCEPTION 'a filed leave cannot be changed' USING ERRCODE = 'restrict_violation';
    END IF;
    IF NOT ((OLD.status = 'PENDING' AND NEW.status IN ('APPROVED', 'REJECTED', 'CANCELLED'))
        OR (OLD.status = 'APPROVED' AND NEW.status = 'CANCELLED')) THEN
        RAISE EXCEPTION 'leave status cannot change from % to %', OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF OLD.decided_at IS NOT NULL AND (NEW.decided_by, NEW.decided_at, NEW.decision_note)
        IS DISTINCT FROM (OLD.decided_by, OLD.decided_at, OLD.decision_note) THEN
        RAISE EXCEPTION 'a leave decision cannot be changed' USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_leave_requests_restrict
    BEFORE UPDATE OR DELETE ON leave_requests
    FOR EACH ROW EXECUTE FUNCTION restrict_leave_request_update();

-- The dates a leave takes, fixed when it is filed (rest days and non-working holidays are not listed
-- for work-day leave types). The time record reads approved leave from here.
CREATE TABLE leave_request_days
(
    leave_request_id uuid         NOT NULL REFERENCES leave_requests (id),
    leave_date       date         NOT NULL,
    days             numeric(2, 1) NOT NULL,
    PRIMARY KEY (leave_request_id, leave_date),
    CONSTRAINT ck_leave_request_days_days CHECK (days IN (0.5, 1.0))
);
CREATE INDEX ix_leave_request_days_date ON leave_request_days (leave_date);
CREATE TRIGGER trg_leave_request_days_append_only
    BEFORE UPDATE OR DELETE ON leave_request_days
    FOR EACH ROW EXECUTE FUNCTION reject_modification();

-- ---------------------------------------------------------------- credit ledger (append-only)

CREATE TABLE leave_ledger_entries
(
    id               uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    employee_id      uuid         NOT NULL REFERENCES employees (id),
    leave_type_id    uuid         NOT NULL REFERENCES leave_types (id),
    leave_year       smallint     NOT NULL,
    entry_type       varchar(20)  NOT NULL,
    days             numeric(6, 1) NOT NULL,
    leave_request_id uuid REFERENCES leave_requests (id),
    reason           varchar(300) NOT NULL,
    recorded_by      uuid REFERENCES users (id),
    recorded_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_leave_ledger_year CHECK (leave_year BETWEEN 2000 AND 2100),
    CONSTRAINT ck_leave_ledger_type CHECK (entry_type IN ('CREDIT', 'ADJUSTMENT', 'USED', 'RESTORED')),
    CONSTRAINT ck_leave_ledger_sign CHECK (
        (entry_type IN ('CREDIT', 'RESTORED') AND days > 0)
            OR (entry_type = 'USED' AND days < 0)
            OR (entry_type = 'ADJUSTMENT' AND days <> 0)),
    CONSTRAINT ck_leave_ledger_request CHECK ((entry_type IN ('USED', 'RESTORED')) = (leave_request_id IS NOT NULL))
);
CREATE INDEX ix_leave_ledger_balance ON leave_ledger_entries (employee_id, leave_type_id, leave_year);
-- One yearly credit per employee, type and year; later changes are adjustments.
CREATE UNIQUE INDEX uk_leave_ledger_yearly_credit ON leave_ledger_entries (employee_id, leave_type_id, leave_year)
    WHERE entry_type = 'CREDIT';
-- A leave is deducted once and restored at most once.
CREATE UNIQUE INDEX uk_leave_ledger_request_entry ON leave_ledger_entries (leave_request_id, entry_type)
    WHERE leave_request_id IS NOT NULL;
CREATE TRIGGER trg_leave_ledger_append_only
    BEFORE UPDATE OR DELETE ON leave_ledger_entries
    FOR EACH ROW EXECUTE FUNCTION reject_modification();
CREATE TRIGGER trg_leave_ledger_no_truncate
    BEFORE TRUNCATE ON leave_ledger_entries
    FOR EACH STATEMENT EXECUTE FUNCTION reject_modification();

-- ---------------------------------------------------------------- permissions

INSERT INTO permissions (code, module, description)
VALUES ('LEAVE_READ', 'LEAVE', 'View leave requests, balances and credit history'),
       ('LEAVE_FILE', 'LEAVE', 'File leave for employees and cancel pending leave'),
       ('LEAVE_APPROVE', 'LEAVE', 'Approve, reject and cancel approved leave'),
       ('LEAVE_MANAGE', 'LEAVE', 'Maintain leave types and leave credits');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.module = 'LEAVE'
WHERE r.code IN ('ADMIN', 'HR');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code = 'LEAVE_READ'
WHERE r.code = 'ACCOUNTING';
