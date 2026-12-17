-- Phase 3: shifts, schedule assignments, holidays, attendance punches.
-- The daily time record (DTR) is computed from these tables on request; it is not stored.

-- ---------------------------------------------------------------- shifts

-- An end_time at or before start_time means the shift ends on the next day (night shift).
-- The break is unpaid and must lie inside the shift; the application checks the placement.
CREATE TABLE shifts
(
    id            uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    code          varchar(20)  NOT NULL,
    name          varchar(120) NOT NULL,
    start_time    time         NOT NULL,
    end_time      time         NOT NULL,
    break_start   time,
    break_minutes integer      NOT NULL DEFAULT 0,
    grace_minutes integer      NOT NULL DEFAULT 0,
    active        boolean      NOT NULL DEFAULT true,
    version       bigint       NOT NULL DEFAULT 0,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_shifts_code_format CHECK (code ~ '^[A-Z0-9_-]+$'),
    CONSTRAINT ck_shifts_break_minutes CHECK (break_minutes BETWEEN 0 AND 240),
    CONSTRAINT ck_shifts_grace_minutes CHECK (grace_minutes BETWEEN 0 AND 60),
    CONSTRAINT ck_shifts_break_pair CHECK ((break_start IS NULL) = (break_minutes = 0))
);
CREATE UNIQUE INDEX uk_shifts_code ON shifts (code);
CREATE TRIGGER trg_shifts_updated_at BEFORE UPDATE ON shifts FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- The times and grace period of a shift that is already assigned cannot change, or past DTRs would
-- change silently. The application enforces this; create a new shift instead. Only the name and the
-- active flag may change.

-- ---------------------------------------------------------------- schedule assignments (effective-dated)

-- rest_day_mask: bit 0 = Monday ... bit 6 = Sunday. 127 (every day off) is not a schedule.
CREATE TABLE employee_schedules
(
    id             uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    employee_id    uuid         NOT NULL REFERENCES employees (id),
    shift_id       uuid         NOT NULL REFERENCES shifts (id),
    rest_day_mask  smallint     NOT NULL,
    effective_from date         NOT NULL,
    effective_to   date,
    reason         varchar(300) NOT NULL,
    recorded_by    uuid REFERENCES users (id),
    recorded_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_employee_schedules_mask CHECK (rest_day_mask BETWEEN 0 AND 126),
    CONSTRAINT ck_employee_schedules_period CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT ex_employee_schedules_no_overlap EXCLUDE USING gist (
        employee_id WITH =,
        daterange(effective_from, effective_to, '[]') WITH &&
        )
);
CREATE INDEX ix_employee_schedules_employee ON employee_schedules (employee_id, effective_from DESC);
CREATE INDEX ix_employee_schedules_shift ON employee_schedules (shift_id);

-- Same rule as compensation rates: never edited or deleted, an open assignment may be closed once.
CREATE OR REPLACE FUNCTION restrict_employee_schedule_update() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'employee_schedules rows cannot be deleted' USING ERRCODE = 'restrict_violation';
    END IF;
    IF OLD.effective_to IS NOT NULL
        OR NEW.effective_to IS NULL
        OR (NEW.id, NEW.employee_id, NEW.shift_id, NEW.rest_day_mask, NEW.effective_from, NEW.reason,
            NEW.recorded_by, NEW.recorded_at)
           IS DISTINCT FROM
           (OLD.id, OLD.employee_id, OLD.shift_id, OLD.rest_day_mask, OLD.effective_from, OLD.reason,
            OLD.recorded_by, OLD.recorded_at) THEN
        RAISE EXCEPTION 'employee_schedules rows are immutable; only closing an open assignment is allowed'
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_employee_schedules_immutable
    BEFORE UPDATE OR DELETE ON employee_schedules
    FOR EACH ROW EXECUTE FUNCTION restrict_employee_schedule_update();

-- ---------------------------------------------------------------- holidays

CREATE TABLE holidays
(
    id           uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    holiday_date date         NOT NULL,
    name         varchar(120) NOT NULL,
    holiday_type varchar(30)  NOT NULL,
    version      bigint       NOT NULL DEFAULT 0,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_holidays_type CHECK (holiday_type IN ('REGULAR', 'SPECIAL_NON_WORKING', 'SPECIAL_WORKING'))
);
CREATE UNIQUE INDEX uk_holidays_date ON holidays (holiday_date);
CREATE TRIGGER trg_holidays_updated_at BEFORE UPDATE ON holidays FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------------------------------------------------------------- punches (append-only raw log)

CREATE TABLE attendance_import_batches
(
    id             uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    file_name      varchar(255) NOT NULL,
    sha256         char(64)     NOT NULL,
    total_rows     integer      NOT NULL,
    inserted_rows  integer      NOT NULL,
    duplicate_rows integer      NOT NULL,
    imported_by    uuid REFERENCES users (id),
    imported_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_attendance_import_batches_counts CHECK (total_rows = inserted_rows + duplicate_rows)
);
CREATE TRIGGER trg_attendance_import_batches_append_only
    BEFORE UPDATE OR DELETE ON attendance_import_batches
    FOR EACH ROW EXECUTE FUNCTION reject_modification();

-- Every punch exactly as received, from any source. Rows are never updated or deleted; a wrong
-- punch is voided in attendance_punch_voids. original_value keeps the source text (e.g. the CSV
-- date and time) because device and spreadsheet clocks are not trusted.
CREATE TABLE attendance_punches
(
    id              uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    employee_id     uuid         NOT NULL REFERENCES employees (id),
    punch_time      timestamptz  NOT NULL,
    punch_type      varchar(10)  NOT NULL,
    source          varchar(20)  NOT NULL,
    original_value  varchar(100),
    -- deferred: an import inserts its punches first, then the batch row with the final counts
    import_batch_id uuid REFERENCES attendance_import_batches (id) DEFERRABLE INITIALLY DEFERRED,
    reason          varchar(300),
    recorded_by     uuid REFERENCES users (id),
    recorded_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_attendance_punches_type CHECK (punch_type IN ('IN', 'OUT', 'UNKNOWN')),
    CONSTRAINT ck_attendance_punches_source CHECK (source IN ('MANUAL', 'CSV_IMPORT', 'BIOMETRIC')),
    CONSTRAINT ck_attendance_punches_manual_reason CHECK (source <> 'MANUAL' OR reason IS NOT NULL),
    CONSTRAINT ck_attendance_punches_import_batch CHECK ((source = 'CSV_IMPORT') = (import_batch_id IS NOT NULL))
);
-- Re-importing the same file, or overlapping exports, must not double punches: duplicates are
-- skipped on insert by this key.
CREATE UNIQUE INDEX uk_attendance_punches_dedupe ON attendance_punches (employee_id, punch_time, punch_type, source);
CREATE INDEX ix_attendance_punches_employee_time ON attendance_punches (employee_id, punch_time);
CREATE TRIGGER trg_attendance_punches_append_only
    BEFORE UPDATE OR DELETE ON attendance_punches
    FOR EACH ROW EXECUTE FUNCTION reject_modification();
CREATE TRIGGER trg_attendance_punches_no_truncate
    BEFORE TRUNCATE ON attendance_punches
    FOR EACH STATEMENT EXECUTE FUNCTION reject_modification();

CREATE TABLE attendance_punch_voids
(
    punch_id  uuid PRIMARY KEY REFERENCES attendance_punches (id),
    reason    varchar(300) NOT NULL,
    voided_by uuid REFERENCES users (id),
    voided_at timestamptz  NOT NULL DEFAULT now()
);
CREATE TRIGGER trg_attendance_punch_voids_append_only
    BEFORE UPDATE OR DELETE ON attendance_punch_voids
    FOR EACH ROW EXECUTE FUNCTION reject_modification();

-- ---------------------------------------------------------------- permissions

INSERT INTO permissions (code, module, description)
VALUES ('ATTENDANCE_READ', 'ATTENDANCE', 'View punches and daily time records'),
       ('ATTENDANCE_MANAGE', 'ATTENDANCE', 'Import punches, add manual punches and void punches'),
       ('SCHEDULE_MANAGE', 'ATTENDANCE', 'Maintain shifts, schedule assignments and holidays');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.module = 'ATTENDANCE'
WHERE r.code IN ('ADMIN', 'HR');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code = 'ATTENDANCE_READ'
WHERE r.code = 'ACCOUNTING';
