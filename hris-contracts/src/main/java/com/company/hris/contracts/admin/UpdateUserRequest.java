package com.company.hris.contracts.admin;

import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateUserRequest(
        @NotBlank @Size(max = 150) String displayName,
        @Email @Size(max = 254) String email,
        UUID employeeId,
        @NotNull Long version) {
}
