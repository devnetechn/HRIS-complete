package com.company.hris.contracts.employee;

import java.time.LocalDate;
import java.util.UUID;

public record EmployeeDetailResponse(
        UUID id,
        String employeeNumber,
        String firstName,
        String middleName,
        String lastName,
        String suffix,
        String fullName,
        LocalDate birthDate,
        Sex sex,
        CivilStatus civilStatus,
        String nationality,
        String email,
        String mobileNumber,
        String phoneNumber,
        String addressLine,
        String city,
        String province,
        String postalCode,
        EmploymentInfoResponse employment,
        GovernmentIdsResponse governmentIds,
        long version) {
}
