package com.company.hris.contracts.auth;

/**
 * Permission codes seeded by Flyway (V2). The backend enforces them; the desktop
 * client only uses them to decide which navigation entries to show.
 */
public final class PermissionCodes {

    public static final String USER_READ = "USER_READ";
    public static final String USER_MANAGE = "USER_MANAGE";
    public static final String ROLE_MANAGE = "ROLE_MANAGE";
    public static final String AUDIT_READ = "AUDIT_READ";
    public static final String SETTINGS_MANAGE = "SETTINGS_MANAGE";
    public static final String COMPANY_MANAGE = "COMPANY_MANAGE";

    public static final String ORG_MANAGE = "ORG_MANAGE";
    public static final String EMPLOYEE_READ = "EMPLOYEE_READ";
    public static final String EMPLOYEE_MANAGE = "EMPLOYEE_MANAGE";
    public static final String EMPLOYEE_SENSITIVE_READ = "EMPLOYEE_SENSITIVE_READ";
    public static final String COMPENSATION_READ = "COMPENSATION_READ";
    public static final String COMPENSATION_MANAGE = "COMPENSATION_MANAGE";
    public static final String EMPLOYEE_DOCUMENT_READ = "EMPLOYEE_DOCUMENT_READ";
    public static final String EMPLOYEE_DOCUMENT_MANAGE = "EMPLOYEE_DOCUMENT_MANAGE";

    public static final String ATTENDANCE_READ = "ATTENDANCE_READ";
    public static final String ATTENDANCE_MANAGE = "ATTENDANCE_MANAGE";
    public static final String SCHEDULE_MANAGE = "SCHEDULE_MANAGE";

    public static final String LEAVE_READ = "LEAVE_READ";
    public static final String LEAVE_FILE = "LEAVE_FILE";
    public static final String LEAVE_APPROVE = "LEAVE_APPROVE";
    public static final String LEAVE_MANAGE = "LEAVE_MANAGE";

    public static final String OVERTIME_APPROVE = "OVERTIME_APPROVE";
    public static final String PAYROLL_READ = "PAYROLL_READ";
    public static final String PAYROLL_PREPARE = "PAYROLL_PREPARE";
    public static final String PAYROLL_APPROVE = "PAYROLL_APPROVE";
    public static final String PAYROLL_SETTINGS = "PAYROLL_SETTINGS";

    private PermissionCodes() {
    }
}
