package com.company.hris.contracts.leave;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A manual credit adjustment for one employee: positive adds days, negative removes them. */
public record LeaveCreditRequest(
        @NotNull UUID leaveTypeId,
        @Min(2000) @Max(2100) int year,
        @NotNull @Digits(integer = 3, fraction = 1) BigDecimal days,
        @NotBlank @Size(max = 300) String reason) {
}
