package com.company.hris.contracts.leave;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * A leave type. {@code tracksBalance} types need credits before they can be filed; other types (for
 * example leave without pay) are unlimited.
 */
public record LeaveTypeRequest(
        @NotBlank @Size(max = 20) @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "letters, digits, - and _ only") String code,
        @NotBlank @Size(max = 120) String name,
        boolean paid,
        boolean tracksBalance,
        @NotNull LeaveCountBasis countBasis,
        boolean allowHalfDay,
        boolean active,
        Long version) {
}
