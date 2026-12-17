package com.company.hris.contracts.employee;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record EmploymentHistoryResponse(
        UUID id,
        EmploymentChangeType changeType,
        LocalDate effectiveDate,
        String departmentName,
        String positionTitle,
        EmploymentType employmentType,
        EmploymentStatus employmentStatus,
        String supervisorName,
        String remarks,
        String recordedBy,
        Instant recordedAt) {
}
