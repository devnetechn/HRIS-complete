package com.company.hris.contracts.payroll;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record ContributionTableResponse(UUID id, ContributionType type, LocalDate effectiveFrom, LocalDate effectiveTo,
                                        String source, List<ContributionBracket> brackets, String createdBy,
                                        Instant createdAt) {
}
