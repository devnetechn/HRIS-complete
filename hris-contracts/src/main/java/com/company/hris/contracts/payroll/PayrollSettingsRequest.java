package com.company.hris.contracts.payroll;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Company payroll rules. {@code workDaysPerYear} converts a monthly rate to a daily rate
 * (monthly x 12 / workDaysPerYear). The other rates are multipliers of the hourly rate.
 */
public record PayrollSettingsRequest(
        @NotNull @Min(200) @Max(366) Integer workDaysPerYear,
        @NotNull @DecimalMin("1") @DecimalMax("12") BigDecimal hoursPerDay,
        @NotNull @DecimalMin("1") @DecimalMax("5") BigDecimal restDayRate,
        @NotNull @DecimalMin("1") @DecimalMax("5") BigDecimal specialHolidayRate,
        @NotNull @DecimalMin("1") @DecimalMax("5") BigDecimal specialHolidayRestRate,
        @NotNull @DecimalMin("1") @DecimalMax("5") BigDecimal regularHolidayRate,
        @NotNull @DecimalMin("1") @DecimalMax("5") BigDecimal regularHolidayRestRate,
        @NotNull @DecimalMin("1") @DecimalMax("5") BigDecimal overtimeRate,
        @NotNull @DecimalMin("1") @DecimalMax("5") BigDecimal overtimePremiumRate,
        @NotNull @DecimalMin("0") @DecimalMax("1") BigDecimal nightDifferentialRate,
        boolean requireSeparateApprover,
        @NotNull Long version) {
}
