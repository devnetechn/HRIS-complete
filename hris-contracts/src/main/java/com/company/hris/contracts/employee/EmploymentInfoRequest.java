package com.company.hris.contracts.employee;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record EmploymentInfoRequest(
        @NotNull LocalDate hireDate,
        @NotNull UUID departmentId,
        @NotNull UUID positionId,
        @NotNull EmploymentType employmentType,
        UUID supervisorId) {
}
