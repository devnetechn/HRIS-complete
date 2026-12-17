package com.company.hris.contracts.payroll;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StopLoanRequest(@NotBlank @Size(max = 300) String reason, @NotNull Long version) {
}
