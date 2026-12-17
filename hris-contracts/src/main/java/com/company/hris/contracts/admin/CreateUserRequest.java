package com.company.hris.contracts.admin;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The server generates a temporary password; the user must change it at the first sign-in. */
public record CreateUserRequest(
        @NotBlank @Pattern(regexp = "^[a-zA-Z0-9._-]{3,64}$",
                message = "use 3 to 64 letters, digits, dots, dashes or underscores") String username,
        @NotBlank @Size(max = 150) String displayName,
        @Email @Size(max = 254) String email,
        @NotEmpty @Size(max = 10) List<@NotBlank String> roles,
        UUID employeeId) {
}
