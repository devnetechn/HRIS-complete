package com.company.hris.contracts.payroll;

/** All fields null when the profile has not been entered yet ({@code exists} false). */
public record CompanyProfileResponse(boolean exists, String registeredName, String tradeName, String tin,
                                     String sssEmployerNo, String philhealthEmployerNo, String pagibigEmployerNo,
                                     String addressLine, String city, String province, String postalCode,
                                     String phone, String email) {
}
