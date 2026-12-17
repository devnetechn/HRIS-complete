package com.company.hris.contracts.payroll;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

/**
 * Monthly contribution for a monthly compensation from {@code lowerBound} to {@code upperBound}
 * (null = no upper limit): the fixed amounts plus each rate times the compensation limited to
 * [{@code baseFloor}, {@code baseCeiling}]. Rates are fractions (0.025 = 2.5%).
 */
public record ContributionBracket(
        @NotNull @DecimalMin("0") BigDecimal lowerBound,
        BigDecimal upperBound,
        @NotNull @DecimalMin("0") BigDecimal employeeFixed,
        @NotNull @DecimalMin("0") BigDecimal employerFixed,
        @NotNull @DecimalMin("0") BigDecimal ecFixed,
        @NotNull @DecimalMin("0") BigDecimal employeeRate,
        @NotNull @DecimalMin("0") BigDecimal employerRate,
        BigDecimal baseFloor,
        BigDecimal baseCeiling) {
}
