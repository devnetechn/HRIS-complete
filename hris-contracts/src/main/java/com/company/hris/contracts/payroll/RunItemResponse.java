package com.company.hris.contracts.payroll;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RunItemResponse(UUID id, UUID runId, UUID employeeId, PayItemKind kind, String label, BigDecimal amount,
                              boolean taxable, String reason, String createdBy, Instant createdAt) {
}
