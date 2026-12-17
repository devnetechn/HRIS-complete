package com.company.hris.contracts.org;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PositionRequest(
        @NotNull UUID departmentId,
        @NotBlank @Size(max = 120) String title,
        @Size(max = 500) String description,
        boolean active,
        Long version) {
}
