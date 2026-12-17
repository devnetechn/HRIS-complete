package com.company.hris.security.application;

import java.util.Set;
import java.util.UUID;

import com.company.hris.contracts.auth.CurrentUserResponse;

/** Principal placed in the security context for an authenticated request. */
public record AuthenticatedUser(
        UUID userId,
        String username,
        String displayName,
        UUID sessionId,
        Set<String> roles,
        Set<String> permissions,
        boolean passwordChangeRequired) {

    public CurrentUserResponse toResponse() {
        return new CurrentUserResponse(userId, username, displayName, roles, permissions, passwordChangeRequired);
    }
}
