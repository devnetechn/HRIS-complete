package com.company.hris.contracts.admin;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UserRolesRequest(@NotEmpty @Size(max = 10) List<@NotBlank String> roles, @NotNull Long version) {
}
