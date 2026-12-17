-- Phase 2: organization structure and employee records.

-- Needed for exclusion constraints that combine "=" on uuid with "&&" on date ranges.
-- btree_gist is a trusted extension, so the database owner may create it.
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- ---------------------------------------------------------------- departments & positions

CREATE TABLE departments
(
    id          uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    code        varchar(20)  NOT NULL,
    name        varchar(120) NOT NULL,
    description varchar(500),
    active      boolean      NOT NULL DEFAULT true,
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_departments_code_format CHECK (code ~ '^[A-Z0-9_-]+$')
);
CREATE UNIQUE INDEX uk_departments_code ON departments (code);
CREATE UNIQUE INDEX uk_departments_name ON departments (lower(name));
CREATE TRIGGER trg_departments_updated_at BEFORE UPDATE ON departments FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE positions
(
    id            uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    department_id uuid         NOT NULL REFERENCES departments (id),
    title         varchar(120) NOT NULL,
    description   varchar(500),
    active        boolean      NOT NULL DEFAULT true,
    version       bigint       NOT NULL DEFAULT 0,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    -- target of the composite FK that guarantees a position belongs to the employee's department
    CONSTRAINT uk_positions_id_department UNIQUE (id, department_id)
);
CREATE UNIQUE INDEX uk_positions_department_title ON positions (department_id, lower(title));
CREATE TRIGGER trg_positions_updated_at BEFORE UPDATE ON positions FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------------------------------------------------------------- employees

CREATE SEQUENCE employee_number_seq START WITH 1 INCREMENT BY 1;

-- Government identifiers are encrypted by the application (AES-256-GCM). The *_index columns hold
-- an HMAC-SHA256 "blind index" of the normalized digits so duplicates can be rejected without
-- storing the number in clear text.
CREATE TABLE employees
(
    id                   uuid PRIMARY KEY     DEFAULT gen_random_uuid(),
    employee_number      varchar(20) NOT NULL,
    first_name           varchar(80) NOT NULL,
    middle_name          varchar(80),
    last_name            varchar(80) NOT NULL,
    suffix               varchar(10),
    birth_date           date        NOT NULL,
    sex                  varchar(10) NOT NULL,
    civil_status         varchar(20) NOT NULL,
    nationality          varchar(60),
    email                varchar(254),
    mobile_number        varchar(20),
    phone_number         varchar(20),
    address_line         varchar(300),
    city                 varchar(100),
    province             varchar(100),
    postal_code          varchar(4),
    tin_encrypted        text,
    tin_index            char(64),
    sss_encrypted        text,
    sss_index            char(64),
    philhealth_encrypted text,
    philhealth_index     char(64),
    pagibig_encrypted    text,
    pagibig_index        char(64),
    created_by           uuid REFERENCES users (id),
    version              bigint      NOT NULL DEFAULT 0,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_employees_number_format CHECK (employee_number ~ '^[A-Z0-9-]{1,20}$'),
    CONSTRAINT ck_employees_sex CHECK (sex IN ('MALE', 'FEMALE')),
    CONSTRAINT ck_employees_civil_status CHECK (civil_status IN
                                                ('SINGLE', 'MARRIED', 'WIDOWED', 'LEGALLY_SEPARATED', 'ANNULLED')),
    CONSTRAINT ck_employees_birth_date CHECK (birth_date > DATE '1900-01-01'),
    CONSTRAINT ck_employees_postal_code CHECK (postal_code ~ '^[0-9]{4}$'),
    CONSTRAINT ck_employees_tin_pair CHECK ((tin_encrypted IS NULL) = (tin_index IS NULL)),
    CONSTRAINT ck_employees_sss_pair CHECK ((sss_encrypted IS NULL) = (sss_index IS NULL)),
    CONSTRAINT ck_employees_philhealth_pair CHECK ((philhealth_encrypted IS NULL) = (philhealth_index IS NULL)),
    CONSTRAINT ck_employees_pagibig_pair CHECK ((pagibig_encrypted IS NULL) = (pagibig_index IS NULL))
);
CREATE UNIQUE INDEX uk_employees_number ON employees (employee_number);
CREATE UNIQUE INDEX uk_employees_tin ON employees (tin_index) WHERE tin_index IS NOT NULL;
CREATE UNIQUE INDEX uk_employees_sss ON employees (sss_index) WHERE sss_index IS NOT NULL;
CREATE UNIQUE INDEX uk_employees_philhealth ON employees (philhealth_index) WHERE philhealth_index IS NOT NULL;
CREATE UNIQUE INDEX uk_employees_pagibig ON employees (pagibig_index) WHERE pagibig_index IS NOT NULL;
CREATE INDEX ix_employees_name ON employees (lower(last_name), lower(first_name));
CREATE TRIGGER trg_employees_updated_at BEFORE UPDATE ON employees FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE users
    ADD CONSTRAINT fk_users_employee FOREIGN KEY (employee_id) REFERENCES employees (id);

-- ---------------------------------------------------------------- current employment (1:1)

CREATE TABLE employment_details
(
    employee_id         uuid PRIMARY KEY REFERENCES employees (id),
    department_id       uuid        NOT NULL,
    position_id         uuid        NOT NULL,
    supervisor_id       uuid REFERENCES employees (id),
    employment_type     varchar(20) NOT NULL,
    employment_status   varchar(20) NOT NULL,
    hire_date           date        NOT NULL,
    regularization_date date,
    separation_date     date,
    separation_reason   varchar(500),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_employment_details_position_department
        FOREIGN KEY (position_id, department_id) REFERENCES positions (id, department_id),
    CONSTRAINT ck_employment_details_type CHECK (employment_type IN
                                                 ('REGULAR', 'PROBATIONARY', 'CONTRACTUAL', 'PROJECT_BASED',
                                                  'SEASONAL', 'CASUAL')),
    CONSTRAINT ck_employment_details_status CHECK (employment_status IN
                                                   ('ACTIVE', 'SUSPENDED', 'RESIGNED', 'TERMINATED',
                                                    'END_OF_CONTRACT', 'RETIRED', 'DECEASED', 'INACTIVE')),
    CONSTRAINT ck_employment_details_not_own_supervisor CHECK (supervisor_id <> employee_id),
    CONSTRAINT ck_employment_details_regularization CHECK (regularization_date IS NULL OR regularization_date >= hire_date),
    CONSTRAINT ck_employment_details_separation CHECK (separation_date IS NULL OR separation_date >= hire_date)
);
CREATE INDEX ix_employment_details_department ON employment_details (department_id);
CREATE INDEX ix_employment_details_position ON employment_details (position_id);
CREATE INDEX ix_employment_details_supervisor ON employment_details (supervisor_id);
CREATE INDEX ix_employment_details_status ON employment_details (employment_status);
CREATE TRIGGER trg_employment_details_updated_at BEFORE UPDATE ON employment_details FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------------------------------------------------------------- employment history (append-only)

CREATE TABLE employment_history
(
    id                uuid PRIMARY KEY     DEFAULT gen_random_uuid(),
    employee_id       uuid        NOT NULL REFERENCES employees (id),
    change_type       varchar(30) NOT NULL,
    effective_date    date        NOT NULL,
    department_id     uuid        NOT NULL,
    position_id       uuid        NOT NULL,
    supervisor_id     uuid REFERENCES employees (id),
    employment_type   varchar(20) NOT NULL,
    employment_status varchar(20) NOT NULL,
    remarks           varchar(500),
    recorded_by       uuid REFERENCES users (id),
    recorded_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_employment_history_position_department
        FOREIGN KEY (position_id, department_id) REFERENCES positions (id, department_id),
    CONSTRAINT ck_employment_history_change_type CHECK (change_type IN
                                                        ('HIRED', 'TRANSFER', 'PROMOTION', 'REGULARIZATION',
                                                         'EMPLOYMENT_TYPE_CHANGE', 'SUSPENSION', 'REINSTATEMENT',
                                                         'SEPARATION', 'REHIRE', 'SUPERVISOR_CHANGE'))
);
CREATE INDEX ix_employment_history_employee ON employment_history (employee_id, effective_date DESC, recorded_at DESC);
CREATE TRIGGER trg_employment_history_append_only
    BEFORE UPDATE OR DELETE ON employment_history
    FOR EACH ROW EXECUTE FUNCTION reject_modification();

-- ---------------------------------------------------------------- emergency contacts

CREATE TABLE employee_contacts
(
    id                     uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    employee_id            uuid         NOT NULL REFERENCES employees (id),
    name                   varchar(150) NOT NULL,
    relationship           varchar(60)  NOT NULL,
    phone_number           varchar(20)  NOT NULL,
    alternate_phone_number varchar(20),
    address                varchar(300),
    is_primary             boolean      NOT NULL DEFAULT false,
    version                bigint       NOT NULL DEFAULT 0,
    created_at             timestamptz  NOT NULL DEFAULT now(),
    updated_at             timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX ix_employee_contacts_employee ON employee_contacts (employee_id);
CREATE UNIQUE INDEX uk_employee_contacts_primary ON employee_contacts (employee_id) WHERE is_primary;
CREATE TRIGGER trg_employee_contacts_updated_at BEFORE UPDATE ON employee_contacts FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------------------------------------------------------------- compensation (effective-dated)

CREATE TABLE compensation_rates
(
    id             uuid PRIMARY KEY       DEFAULT gen_random_uuid(),
    employee_id    uuid          NOT NULL REFERENCES employees (id),
    rate_type      varchar(10)   NOT NULL,
    amount         numeric(14, 2) NOT NULL,
    currency       char(3)       NOT NULL DEFAULT 'PHP',
    effective_from date          NOT NULL,
    effective_to   date,
    reason         varchar(300)  NOT NULL,
    recorded_by    uuid REFERENCES users (id),
    recorded_at    timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT ck_compensation_rates_type CHECK (rate_type IN ('MONTHLY', 'DAILY', 'HOURLY')),
    CONSTRAINT ck_compensation_rates_amount CHECK (amount > 0),
    CONSTRAINT ck_compensation_rates_currency CHECK (currency = 'PHP'),
    CONSTRAINT ck_compensation_rates_period CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT ex_compensation_rates_no_overlap EXCLUDE USING gist (
        employee_id WITH =,
        daterange(effective_from, effective_to, '[]') WITH &&
        )
);
CREATE INDEX ix_compensation_rates_employee ON compensation_rates (employee_id, effective_from DESC);

-- A rate is never edited or deleted. The only permitted change is closing an open rate
-- (setting effective_to once) when a newer rate takes over.
CREATE OR REPLACE FUNCTION restrict_compensation_rate_update() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'compensation_rates rows cannot be deleted' USING ERRCODE = 'restrict_violation';
    END IF;
    IF OLD.effective_to IS NOT NULL
        OR NEW.effective_to IS NULL
        OR (NEW.id, NEW.employee_id, NEW.rate_type, NEW.amount, NEW.currency, NEW.effective_from, NEW.reason,
            NEW.recorded_by, NEW.recorded_at)
           IS DISTINCT FROM
           (OLD.id, OLD.employee_id, OLD.rate_type, OLD.amount, OLD.currency, OLD.effective_from, OLD.reason,
            OLD.recorded_by, OLD.recorded_at) THEN
        RAISE EXCEPTION 'compensation_rates rows are immutable; only closing an open rate is allowed'
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_compensation_rates_immutable
    BEFORE UPDATE OR DELETE ON compensation_rates
    FOR EACH ROW EXECUTE FUNCTION restrict_compensation_rate_update();

-- ---------------------------------------------------------------- employee documents

CREATE TABLE employee_documents
(
    id            uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    employee_id   uuid         NOT NULL REFERENCES employees (id),
    document_type varchar(30)  NOT NULL,
    title         varchar(200) NOT NULL,
    file_name     varchar(255) NOT NULL,
    content_type  varchar(100) NOT NULL,
    size_bytes    bigint       NOT NULL,
    sha256        char(64)     NOT NULL,
    uploaded_by   uuid REFERENCES users (id),
    uploaded_at   timestamptz  NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    deleted_by    uuid REFERENCES users (id),
    CONSTRAINT ck_employee_documents_type CHECK (document_type IN
                                                 ('CONTRACT', 'RESUME', 'NBI_CLEARANCE', 'BIRTH_CERTIFICATE',
                                                  'MARRIAGE_CERTIFICATE', 'GOVERNMENT_ID', 'DIPLOMA', 'MEDICAL',
                                                  'CLEARANCE', 'MEMO', 'OTHER')),
    CONSTRAINT ck_employee_documents_size CHECK (size_bytes > 0 AND size_bytes <= 20971520),
    CONSTRAINT ck_employee_documents_deleted CHECK ((deleted_at IS NULL) = (deleted_by IS NULL))
);
CREATE INDEX ix_employee_documents_employee ON employee_documents (employee_id) WHERE deleted_at IS NULL;

-- File bytes live in their own table so listing documents never loads them. Encrypted with AES-GCM.
CREATE TABLE employee_document_contents
(
    document_id       uuid PRIMARY KEY REFERENCES employee_documents (id),
    encrypted_content bytea NOT NULL
);

-- ---------------------------------------------------------------- permissions & settings

INSERT INTO permissions (code, module, description)
VALUES ('ORG_MANAGE', 'EMPLOYEE', 'Maintain departments and positions'),
       ('EMPLOYEE_READ', 'EMPLOYEE', 'View employee records'),
       ('EMPLOYEE_MANAGE', 'EMPLOYEE', 'Create and update employee records and employment changes'),
       ('EMPLOYEE_SENSITIVE_READ', 'EMPLOYEE', 'View full government ID numbers'),
       ('COMPENSATION_READ', 'EMPLOYEE', 'View salary and rate history'),
       ('COMPENSATION_MANAGE', 'EMPLOYEE', 'Record new salary rates'),
       ('EMPLOYEE_DOCUMENT_READ', 'EMPLOYEE', 'View and download employee documents'),
       ('EMPLOYEE_DOCUMENT_MANAGE', 'EMPLOYEE', 'Upload and remove employee documents');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.module = 'EMPLOYEE'
WHERE r.code IN ('ADMIN', 'HR');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code IN ('EMPLOYEE_READ', 'EMPLOYEE_SENSITIVE_READ', 'COMPENSATION_READ')
WHERE r.code = 'ACCOUNTING';

INSERT INTO system_settings (setting_key, setting_value, value_type, description)
VALUES ('employee.number.prefix', 'EMP-', 'STRING', 'Prefix of generated employee numbers'),
       ('employee.number.digits', '5', 'INTEGER', 'Zero-padded digits of generated employee numbers');
