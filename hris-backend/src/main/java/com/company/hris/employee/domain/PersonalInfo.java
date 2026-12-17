package com.company.hris.employee.domain;

import java.time.LocalDate;

import com.company.hris.contracts.employee.CivilStatus;
import com.company.hris.contracts.employee.Sex;

/** Personal details of an employee, already trimmed and normalized. */
public record PersonalInfo(
        String firstName,
        String middleName,
        String lastName,
        String suffix,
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
        String postalCode) {
}
