package com.company.hris.contracts.payroll;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;

public record CreatePayrollRequest(
        @NotNull PayFrequency frequency,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        @NotNull LocalDate payDate,
        @NotNull ContributionPortion contributionPortion) {
}
