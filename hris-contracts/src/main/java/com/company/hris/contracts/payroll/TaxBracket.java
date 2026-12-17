package com.company.hris.contracts.payroll;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

/**
 * Withholding tax for taxable compensation from {@code lowerBound} to {@code upperBound} (null = no
 * limit): {@code baseTax + rate x (taxable - excessOver)}. The rate is a fraction (0.15 = 15%).
 */
public record TaxBracket(
        @NotNull @DecimalMin("0") BigDecimal lowerBound,
        BigDecimal upperBound,
        @NotNull @DecimalMin("0") BigDecimal baseTax,
        @NotNull @DecimalMin("0") @DecimalMax(value = "1", inclusive = false) BigDecimal rate,
        @NotNull @DecimalMin("0") BigDecimal excessOver) {
}
