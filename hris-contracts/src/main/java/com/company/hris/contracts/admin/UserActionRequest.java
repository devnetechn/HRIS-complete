package com.company.hris.contracts.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Disable, enable, unlock, reset password or sign out everywhere. */
public record UserActionRequest(@Size(max = 300) String reason, @NotNull Long version) {
}
