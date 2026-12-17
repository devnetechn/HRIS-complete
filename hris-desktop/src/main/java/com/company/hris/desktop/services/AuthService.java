package com.company.hris.desktop.services;

import java.util.Map;

import com.company.hris.contracts.auth.ChangePasswordRequest;
import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.LoginRequest;
import com.company.hris.contracts.auth.LoginResponse;
import com.company.hris.desktop.api.ApiClient;
import com.company.hris.desktop.api.ApiException;
import com.company.hris.desktop.auth.SessionManager;

public class AuthService {

    private final ApiClient api;
    private final SessionManager session;

    public AuthService(ApiClient api, SessionManager session) {
        this.api = api;
        this.session = session;
    }

    public CurrentUserResponse login(String username, String password) {
        LoginResponse response = api.post("/api/v1/auth/login", new LoginRequest(username, password), LoginResponse.class);
        session.start(response);
        return response.user();
    }

    public void logout() {
        try {
            if (session.isSignedIn()) {
                api.post("/api/v1/auth/logout", null);
            }
        } catch (ApiException ignored) {
            // The local session is cleared regardless; the server expires the token on its own.
        } finally {
            session.clear();
        }
    }

    public void changePassword(String currentPassword, String newPassword) {
        api.post("/api/v1/auth/change-password", new ChangePasswordRequest(currentPassword, newPassword));
        session.updateUser(api.get("/api/v1/auth/me", Map.of(), CurrentUserResponse.class));
    }
}
