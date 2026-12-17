package com.company.hris.contracts.leave;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Files a leave for an employee. {@code halfDay} is allowed only for a single day. */
public record FileLeaveRequest(
        @NotNull UUID leaveTypeId,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        boolean halfDay,
        @NotBlank @Size(max = 500) String reason) {
}
