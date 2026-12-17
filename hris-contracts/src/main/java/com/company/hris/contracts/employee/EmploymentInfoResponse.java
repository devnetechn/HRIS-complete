package com.company.hris.contracts.employee;

import java.time.LocalDate;
import java.util.UUID;

public record EmploymentInfoResponse(
        UUID departmentId,
        String departmentName,
        UUID positionId,
        String positionTitle,
        UUID supervisorId,
        String supervisorName,
        EmploymentType employmentType,
        EmploymentStatus employmentStatus,
        LocalDate hireDate,
        LocalDate regularizationDate,
        LocalDate separationDate,
        String separationReason) {
}
