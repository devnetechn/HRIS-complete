package com.company.hris.contracts.payroll;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** {@code warnings} lists employees left out of the last computation and why. */
public record PayrollRunResponse(UUID id, UUID periodId, PayFrequency frequency, LocalDate startDate,
                                 LocalDate endDate, LocalDate payDate, ContributionPortion contributionPortion,
                                 PayrollStatus status, int employeeCount, BigDecimal totalGross,
                                 BigDecimal totalDeductions, BigDecimal totalNet, BigDecimal totalEmployer,
                                 int employeesWithWarnings, List<String> warnings, String computedBy, Instant computedAt,
                                 String submittedBy, Instant submittedAt, String approvedBy, Instant approvedAt,
                                 String finalizedBy, Instant finalizedAt, String cancelledBy, Instant cancelledAt,
                                 String cancelReason, long version) {
}
