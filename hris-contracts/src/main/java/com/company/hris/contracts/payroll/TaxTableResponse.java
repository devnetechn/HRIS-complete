package com.company.hris.contracts.payroll;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record TaxTableResponse(UUID id, PayFrequency frequency, LocalDate effectiveFrom, LocalDate effectiveTo,
                               String source, List<TaxBracket> brackets, String createdBy, Instant createdAt) {
}
