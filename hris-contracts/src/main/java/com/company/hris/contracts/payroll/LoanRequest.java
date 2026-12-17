package com.company.hris.contracts.payroll;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code principal} is the total to pay back through payroll; {@code amortization} is deducted each payroll. */
public record LoanRequest(
        @NotNull LoanType loanType,
        @NotBlank @Size(max = 200) String description,
        @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal principal,
        @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amortization,
        @NotNull LocalDate startDate) {
}
