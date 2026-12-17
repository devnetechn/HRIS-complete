-- Phase 1 foundation: shared helpers, security domain, audit log, settings, company profile.
-- Time values are stored as timestamptz (UTC instants). Business dates are resolved in Asia/Manila
-- by the application.

CREATE OR REPLACE FUNCTION set_updated_at() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION reject_modification() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'Table % is append-only; % is not allowed', TG_TABLE_NAME, TG_OP
        USING ERRCODE = 'restrict_violation';
END;
$$;

-- ---------------------------------------------------------------- roles & permissions

CREATE TABLE roles
(
    id          uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    code        varchar(40)  NOT NULL,
    name        varchar(100) NOT NULL,
    description varchar(500),
    system_role boolean      NOT NULL DEFAULT false,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_roles_code UNIQUE (code),
    CONSTRAINT ck_roles_code_format CHECK (code ~ '^[A-Z][A-Z0-9_]*$')
);

CREATE TABLE permissions
(
    id          uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    code        varchar(60)  NOT NULL,
    module      varchar(40)  NOT NULL,
    description varchar(500) NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_permissions_code UNIQUE (code),
    CONSTRAINT ck_permissions_code_format CHECK (code ~ '^[A-Z][A-Z0-9_]*$')
);

CREATE TABLE role_permissions
(
    role_id       uuid NOT NULL REFERENCES roles (id) ON DELETE CASCADE,
    permission_id uuid NOT NULL REFERENCES permissions (id) ON DELETE RESTRICT,
    PRIMARY KEY (role_id, permission_id)
);
CREATE INDEX ix_role_permissions_permission ON role_permissions (permission_id);

-- ---------------------------------------------------------------- users

CREATE TABLE users
(
    id                    uuid PRIMARY KEY      DEFAULT gen_random_uuid(),
    username              varchar(64)  NOT NULL,
    display_name          varchar(150) NOT NULL,
    email                 varchar(254),
    password_hash         varchar(100) NOT NULL,
    status                varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    must_change_password  boolean      NOT NULL DEFAULT true,
    failed_login_attempts integer      NOT NULL DEFAULT 0,
    locked_until          timestamptz,
    password_changed_at   timestamptz,
    last_login_at         timestamptz,
    -- employee link is added as a foreign key in the employee-domain migration (Phase 2)
    employee_id           uuid,
    version               bigint       NOT NULL DEFAULT 0,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_users_failed_attempts CHECK (failed_login_attempts >= 0),
    CONSTRAINT ck_users_username_format CHECK (username ~ '^[a-z0-9._-]{3,64}$')
);
CREATE UNIQUE INDEX uk_users_username ON users (username);
CREATE UNIQUE INDEX uk_users_email ON users (lower(email)) WHERE email IS NOT NULL;
CREATE UNIQUE INDEX uk_users_employee ON users (employee_id) WHERE employee_id IS NOT NULL;
CREATE TRIGGER trg_users_updated_at BEFORE UPDATE ON users FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_roles_updated_at BEFORE UPDATE ON roles FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE user_roles
(
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id    uuid        NOT NULL REFERENCES roles (id) ON DELETE RESTRICT,
    granted_at timestamptz NOT NULL DEFAULT now(),
    granted_by uuid REFERENCES users (id),
    PRIMARY KEY (user_id, role_id)
);
CREATE INDEX ix_user_roles_role ON user_roles (role_id);

-- ---------------------------------------------------------------- sessions

-- Only the SHA-256 hash of the bearer token is stored; the raw token exists only on the client.
CREATE TABLE user_sessions
(
    id             uuid PRIMARY KEY     DEFAULT gen_random_uuid(),
    user_id        uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash     char(64)    NOT NULL,
    created_at     timestamptz NOT NULL DEFAULT now(),
    last_seen_at   timestamptz NOT NULL DEFAULT now(),
    expires_at     timestamptz NOT NULL,
    revoked_at     timestamptz,
    revoked_reason varchar(40),
    client_ip      varchar(45),
    user_agent     varchar(255),
    CONSTRAINT uk_user_sessions_token UNIQUE (token_hash),
    CONSTRAINT ck_user_sessions_expiry CHECK (expires_at > created_at)
);
CREATE INDEX ix_user_sessions_user_active ON user_sessions (user_id) WHERE revoked_at IS NULL;

-- ---------------------------------------------------------------- audit log (append-only)

CREATE TABLE audit_logs
(
    id             uuid PRIMARY KEY     DEFAULT gen_random_uuid(),
    occurred_at    timestamptz NOT NULL DEFAULT now(),
    actor_user_id  uuid REFERENCES users (id) ON DELETE RESTRICT,
    actor_username varchar(64),
    action         varchar(60) NOT NULL,
    entity_type    varchar(60),
    entity_id      varchar(64),
    outcome        varchar(20) NOT NULL,
    details        jsonb,
    ip_address     varchar(45),
    correlation_id varchar(64),
    CONSTRAINT ck_audit_logs_outcome CHECK (outcome IN ('SUCCESS', 'FAILURE', 'DENIED'))
);
CREATE INDEX ix_audit_logs_occurred_at ON audit_logs (occurred_at DESC);
CREATE INDEX ix_audit_logs_actor ON audit_logs (actor_user_id, occurred_at DESC);
CREATE INDEX ix_audit_logs_entity ON audit_logs (entity_type, entity_id);
CREATE INDEX ix_audit_logs_action ON audit_logs (action, occurred_at DESC);

-- Users are disabled, never deleted, so audit rows keep a valid actor reference forever.
CREATE TRIGGER trg_audit_logs_append_only
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION reject_modification();
CREATE TRIGGER trg_audit_logs_no_truncate
    BEFORE TRUNCATE ON audit_logs
    FOR EACH STATEMENT EXECUTE FUNCTION reject_modification();

-- ---------------------------------------------------------------- system settings

CREATE TABLE system_settings
(
    setting_key   varchar(100) PRIMARY KEY,
    setting_value text         NOT NULL,
    value_type    varchar(20)  NOT NULL,
    description   varchar(500),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    updated_by    uuid REFERENCES users (id),
    CONSTRAINT ck_system_settings_type CHECK (value_type IN ('STRING', 'INTEGER', 'DECIMAL', 'BOOLEAN', 'DURATION', 'DATE'))
);
CREATE TRIGGER trg_system_settings_updated_at BEFORE UPDATE ON system_settings FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ---------------------------------------------------------------- company profile (single company)

CREATE TABLE company_profile
(
    id                  smallint PRIMARY KEY DEFAULT 1,
    registered_name     varchar(200) NOT NULL,
    trade_name          varchar(200),
    tin                 varchar(20),
    sss_employer_no     varchar(20),
    philhealth_employer_no varchar(20),
    pagibig_employer_no varchar(20),
    address_line        varchar(300),
    city                varchar(100),
    province            varchar(100),
    postal_code         varchar(10),
    phone               varchar(40),
    email               varchar(254),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_company_profile_single_row CHECK (id = 1)
);
CREATE TRIGGER trg_company_profile_updated_at BEFORE UPDATE ON company_profile FOR EACH ROW EXECUTE FUNCTION set_updated_at();
