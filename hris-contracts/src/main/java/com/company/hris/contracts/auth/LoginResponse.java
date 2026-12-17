package com.company.hris.contracts.auth;

import java.time.Instant;

public record LoginResponse(String accessToken, Instant expiresAt, CurrentUserResponse user) {

    @Override
    public String toString() {
        return "LoginResponse[accessToken=****, expiresAt=" + expiresAt + ", user=" + user + "]";
    }
}
