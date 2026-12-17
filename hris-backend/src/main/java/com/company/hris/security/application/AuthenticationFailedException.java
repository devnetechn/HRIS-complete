package com.company.hris.security.application;

import org.springframework.http.HttpStatus;

import com.company.hris.common.error.ApiException;

/**
 * Deliberately uniform: unknown user, wrong password, disabled and locked accounts all produce
 * the same response so the login endpoint does not reveal which usernames exist.
 */
public class AuthenticationFailedException extends ApiException {

    public AuthenticationFailedException() {
        super(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                "Invalid username or password, or the account is locked. "
                        + "Contact your administrator if this continues.");
    }
}
