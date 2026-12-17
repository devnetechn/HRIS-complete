package com.company.hris.contracts.payroll;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code source} names the circular the table comes from, e.g. "SSS Circular 2024-006". */
public record ContributionTableRequest(
        @NotNull ContributionType type,
        @NotNull LocalDate effectiveFrom,
        @NotBlank @Size(max = 300) String source,
        @NotEmpty @Size(max = 200) List<@Valid ContributionBracket> brackets) {
}
