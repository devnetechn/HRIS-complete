package com.company.hris.desktop.views.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.company.hris.contracts.admin.UserResponse;

class UsersRolesViewTest {

    static UserResponse user(boolean active, boolean locked, boolean mustChange) {
        return new UserResponse(UUID.randomUUID(), "a.user", "A User", null, active, locked,
                locked ? Instant.now().plusSeconds(600) : null, mustChange, null, null, List.of("HR"), null, null,
                null, 0, Instant.now(), 0);
    }

    @Test
    void statusShowsTheMostImportantStateFirst() {
        assertEquals("Disabled", UsersRolesView.status(user(false, true, true)));
        assertEquals("Locked", UsersRolesView.status(user(true, true, true)));
        assertEquals("Must change password", UsersRolesView.status(user(true, false, true)));
        assertEquals("Active", UsersRolesView.status(user(true, false, false)));
    }
}
