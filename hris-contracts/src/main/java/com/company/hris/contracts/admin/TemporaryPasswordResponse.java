package com.company.hris.contracts.admin;

/** Shown once to the administrator, who hands it to the user; it is never stored in plain text. */
public record TemporaryPasswordResponse(UserResponse user, String temporaryPassword) {
}
