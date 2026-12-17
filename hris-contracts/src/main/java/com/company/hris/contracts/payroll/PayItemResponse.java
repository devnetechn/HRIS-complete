package com.company.hris.contracts.payroll;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record PayItemResponse(UUID id, UUID employeeId, PayItemKind kind, String name, BigDecimal amount,
                              boolean taxable, LocalDate effectiveFrom, LocalDate effectiveTo, long version) {
}
