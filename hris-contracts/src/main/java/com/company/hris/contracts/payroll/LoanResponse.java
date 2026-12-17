package com.company.hris.contracts.payroll;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** {@code paid} is the total deducted by finalized payrolls; {@code balance} = principal - paid. */
public record LoanResponse(UUID id, UUID employeeId, LoanType loanType, String description, BigDecimal principal,
                           BigDecimal amortization, LocalDate startDate, LoanStatus status, String stopReason,
                           BigDecimal paid, BigDecimal balance, String createdBy, Instant createdAt, long version) {
}
