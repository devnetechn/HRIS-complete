package com.company.hris.contracts.leave;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Gives the yearly credit of a leave type to every active or suspended employee who does not have
 * it yet for that year.
 */
public record BulkLeaveCreditRequest(
        @NotNull UUID leaveTypeId,
        @Min(2000) @Max(2100) int year,
        @NotNull @DecimalMin(value = "0.5") @Digits(integer = 3, fraction = 1) BigDecimal days,
        @NotBlank @Size(max = 300) String reason) {
}
