package com.company.hris.contracts.payroll;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A one-time earning or deduction in a draft payroll, such as a bonus or a correction of an earlier payroll. */
public record RunItemRequest(
        @NotNull UUID employeeId,
        @NotNull PayItemKind kind,
        @NotBlank @Size(max = 100) String label,
        @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
        boolean taxable,
        @NotBlank @Size(max = 300) String reason) {
}
