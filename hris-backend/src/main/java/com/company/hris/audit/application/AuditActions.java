package com.company.hris.audit.application;

public final class AuditActions {

    public static final String LOGIN = "AUTH_LOGIN";
    public static final String LOGOUT = "AUTH_LOGOUT";
    public static final String ACCOUNT_LOCKED = "AUTH_ACCOUNT_LOCKED";
    public static final String PASSWORD_CHANGED = "AUTH_PASSWORD_CHANGED";
    public static final String ADMIN_BOOTSTRAPPED = "SECURITY_ADMIN_BOOTSTRAPPED";
    public static final String ACCESS_DENIED = "SECURITY_ACCESS_DENIED";

    private AuditActions() {
    }
}
