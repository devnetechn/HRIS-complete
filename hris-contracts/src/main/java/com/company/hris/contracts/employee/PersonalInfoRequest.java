package com.company.hris.contracts.employee;

import java.time.LocalDate;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PersonalInfoRequest(
        @NotBlank @Size(max = 80) String firstName,
        @Size(max = 80) String middleName,
        @NotBlank @Size(max = 80) String lastName,
        @Size(max = 10) String suffix,
        @NotNull @Past LocalDate birthDate,
        @NotNull Sex sex,
        @NotNull CivilStatus civilStatus,
        @Size(max = 60) String nationality,
        @Email @Size(max = 254) String email,
        @Pattern(regexp = "^[0-9+()\\- ]{7,20}$", message = "must be a valid phone number") String mobileNumber,
        @Pattern(regexp = "^[0-9+()\\- ]{7,20}$", message = "must be a valid phone number") String phoneNumber,
        @Size(max = 300) String addressLine,
        @Size(max = 100) String city,
        @Size(max = 100) String province,
        @Pattern(regexp = "^[0-9]{4}$", message = "must be a 4-digit ZIP code") String postalCode,
        Long version) {
}
