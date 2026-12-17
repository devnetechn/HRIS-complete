package com.company.hris.contracts.employee;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record CompensationRateResponse(UUID id, RateType rateType, BigDecimal amount, LocalDate effectiveFrom,
                                       LocalDate effectiveTo, String reason, String recordedBy, Instant recordedAt) {
}
