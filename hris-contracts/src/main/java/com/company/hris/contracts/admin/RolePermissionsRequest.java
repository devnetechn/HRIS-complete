package com.company.hris.contracts.admin;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RolePermissionsRequest(@NotNull @Size(max = 200) List<@NotBlank String> permissions) {
}
