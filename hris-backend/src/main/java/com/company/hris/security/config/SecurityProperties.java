package com.company.hris.security.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("hris.security")
public record SecurityProperties(
        Duration sessionIdleTimeout,
        Duration sessionAbsoluteTimeout,
        int lockoutMaxAttempts,
        Duration lockoutDuration,
        int bcryptStrength,
        Bootstrap bootstrap) {

    public SecurityProperties {
        requirePositive(sessionIdleTimeout, "session-idle-timeout");
        requirePositive(sessionAbsoluteTimeout, "session-absolute-timeout");
        requirePositive(lockoutDuration, "lockout-duration");
        if (lockoutMaxAttempts < 1) {
            throw new IllegalArgumentException("hris.security.lockout-max-attempts must be at least 1");
        }
        if (bcryptStrength < 10 || bcryptStrength > 16) {
            throw new IllegalArgumentException("hris.security.bcrypt-strength must be between 10 and 16");
        }
        if (bootstrap == null) {
            bootstrap = new Bootstrap(null, null);
        }
    }

    public record Bootstrap(String adminUsername, String adminPassword) {

        public boolean isConfigured() {
            return adminUsername != null && !adminUsername.isBlank()
                    && adminPassword != null && !adminPassword.isBlank();
        }

        @Override
        public String toString() {
            return "Bootstrap[adminUsername=" + adminUsername + ", adminPassword=****]";
        }
    }

    private static void requirePositive(Duration value, String name) {
        if (value == null || value.isNegative() || value.isZero()) {
            throw new IllegalArgumentException("hris.security." + name + " must be a positive duration");
        }
    }
}
