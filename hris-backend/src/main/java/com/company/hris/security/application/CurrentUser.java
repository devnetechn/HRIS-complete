package com.company.hris.security.application;

import java.util.Optional;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Access to the authenticated principal of the current request. */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static Optional<AuthenticatedUser> get() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
            return Optional.of(user);
        }
        return Optional.empty();
    }

    public static UUID idOrNull() {
        return get().map(AuthenticatedUser::userId).orElse(null);
    }

    public static boolean hasPermission(String permission) {
        return get().map(user -> user.permissions().contains(permission)).orElse(false);
    }
}
