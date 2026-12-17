package com.company.hris.contracts.payroll;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code note} is required to return or cancel a payroll. */
public record PayrollActionRequest(@Size(max = 500) String note, @NotNull Long version) {
}
