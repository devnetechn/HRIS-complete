package com.company.hris.desktop.auth;

import java.util.Optional;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.LoginResponse;

/**
 * Holds the signed-in session in memory only. The token is never written to disk, so closing
 * the application always ends the session on this workstation.
 */
public class SessionManager {

    private volatile String accessToken;
    private volatile CurrentUserResponse currentUser;

    public void start(LoginResponse login) {
        this.accessToken = login.accessToken();
        this.currentUser = login.user();
    }

    public void updateUser(CurrentUserResponse user) {
        this.currentUser = user;
    }

    public void clear() {
        this.accessToken = null;
        this.currentUser = null;
    }

    public String accessToken() {
        return accessToken;
    }

    public Optional<CurrentUserResponse> currentUser() {
        return Optional.ofNullable(currentUser);
    }

    public boolean isSignedIn() {
        return accessToken != null;
    }

    public boolean can(String permission) {
        CurrentUserResponse user = currentUser;
        return user != null && user.hasPermission(permission);
    }
}
