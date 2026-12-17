package com.company.hris.contracts.employee;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A dated change to an employee's employment. Fields left null keep their current value; which
 * fields are required depends on {@code changeType} and is validated by the server.
 */
public record EmploymentChangeRequest(
        @NotNull EmploymentChangeType changeType,
        @NotNull LocalDate effectiveDate,
        UUID departmentId,
        UUID positionId,
        EmploymentType employmentType,
        EmploymentStatus employmentStatus,
        UUID supervisorId,
        @Size(max = 500) String remarks,
        @NotNull Long version) {
}
