-- Reference data: built-in roles and the Phase 1 permission set.
-- Later phases add their own permissions in their own migrations.

INSERT INTO roles (code, name, description, system_role)
VALUES ('ADMIN', 'Administrator', 'Manages users, roles, system settings and audit review', true),
       ('HR', 'Human Resources', 'Manages employees, attendance and leave', true),
       ('ACCOUNTING', 'Accounting', 'Prepares and reviews payroll', true),
       ('SUPERVISOR', 'Supervisor', 'Approves requests of direct reports', true),
       ('EMPLOYEE', 'Employee', 'Self-service access to own records', true);

INSERT INTO permissions (code, module, description)
VALUES ('USER_READ', 'SECURITY', 'View user accounts'),
       ('USER_MANAGE', 'SECURITY', 'Create, disable, unlock user accounts and reset passwords'),
       ('ROLE_MANAGE', 'SECURITY', 'Assign roles and permissions'),
       ('AUDIT_READ', 'AUDIT', 'View the audit log'),
       ('SETTINGS_MANAGE', 'ADMIN', 'Change system settings'),
       ('COMPANY_MANAGE', 'ADMIN', 'Maintain the company profile');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         CROSS JOIN permissions p
WHERE r.code = 'ADMIN';

INSERT INTO system_settings (setting_key, setting_value, value_type, description)
VALUES ('company.timezone', 'Asia/Manila', 'STRING', 'Timezone used to resolve work dates and payroll cutoffs');
