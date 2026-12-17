package com.company.hris.contracts.employee;

import java.time.LocalDate;
import java.util.UUID;

public record EmployeeSummaryResponse(
        UUID id,
        String employeeNumber,
        String fullName,
        String departmentName,
        String positionTitle,
        EmploymentType employmentType,
        EmploymentStatus employmentStatus,
        LocalDate hireDate) {
}
