package com.company.hris.contracts.admin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A user account as administrators see it. Never carries the password hash. */
public record UserResponse(
        UUID id,
        String username,
        String displayName,
        String email,
        boolean active,
        boolean locked,
        Instant lockedUntil,
        boolean mustChangePassword,
        Instant lastLoginAt,
        Instant passwordChangedAt,
        List<String> roles,
        UUID employeeId,
        String employeeNumber,
        String employeeName,
        int activeSessions,
        Instant createdAt,
        long version) {
}
