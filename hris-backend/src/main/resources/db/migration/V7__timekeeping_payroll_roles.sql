-- Separation of duties (maker-checker):
--   Timekeeping encodes and corrects time and approves overtime;
--   Payroll prepares payroll; Accounting approves and finalizes it and keeps the rates and tables;
--   HR keeps employees, leave and schedules and only views time.
-- After this migration, HR users who did time or payroll work need the Timekeeping or Payroll role.

INSERT INTO roles (code, name, description, system_role)
VALUES ('TIMEKEEPING', 'Timekeeping', 'Encodes and corrects time and approves overtime', true),
       ('PAYROLL', 'Payroll', 'Prepares payroll for approval', true);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code IN ('EMPLOYEE_READ', 'ATTENDANCE_READ', 'ATTENDANCE_MANAGE', 'OVERTIME_APPROVE',
                                          'LEAVE_READ')
WHERE r.code = 'TIMEKEEPING';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
         JOIN permissions p ON p.code IN ('EMPLOYEE_READ', 'EMPLOYEE_SENSITIVE_READ', 'COMPENSATION_READ',
                                          'ATTENDANCE_READ', 'LEAVE_READ', 'PAYROLL_READ', 'PAYROLL_PREPARE')
WHERE r.code = 'PAYROLL';

DELETE
FROM role_permissions rp
    USING roles r, permissions p
WHERE rp.role_id = r.id
  AND rp.permission_id = p.id
  AND ((r.code = 'HR' AND p.code IN ('ATTENDANCE_MANAGE', 'OVERTIME_APPROVE', 'PAYROLL_READ', 'PAYROLL_PREPARE'))
    OR (r.code = 'ACCOUNTING' AND p.code = 'PAYROLL_PREPARE'));

-- The person who submits a payroll may not approve it, Administrator included.
UPDATE payroll_settings
SET require_separate_approver = true
WHERE id = 1;
