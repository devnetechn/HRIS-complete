package com.company.hris.contracts.payroll;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The company details printed on payslips. */
public record CompanyProfileRequest(
        @NotBlank @Size(max = 200) String registeredName,
        @Size(max = 200) String tradeName,
        @Size(max = 20) String tin,
        @Size(max = 20) String sssEmployerNo,
        @Size(max = 20) String philhealthEmployerNo,
        @Size(max = 20) String pagibigEmployerNo,
        @Size(max = 300) String addressLine,
        @Size(max = 100) String city,
        @Size(max = 100) String province,
        @Size(max = 10) String postalCode,
        @Size(max = 40) String phone,
        @Email @Size(max = 254) String email) {
}
