package com.company.hris.contracts.auth;

import java.util.Set;
import java.util.UUID;

public record CurrentUserResponse(
        UUID id,
        String username,
        String displayName,
        Set<String> roles,
        Set<String> permissions,
        boolean passwordChangeRequired) {

    public boolean hasPermission(String permission) {
        return permissions != null && permissions.contains(permission);
    }
}
