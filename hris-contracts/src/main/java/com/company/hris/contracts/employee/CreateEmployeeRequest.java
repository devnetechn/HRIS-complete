package com.company.hris.contracts.employee;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * @param employeeNumber optional; when blank the server generates the next number. Supply it when
 *                       encoding existing staff who already have numbers.
 */
public record CreateEmployeeRequest(
        @Pattern(regexp = "^[A-Za-z0-9-]{1,20}$", message = "letters, digits and - only, at most 20") String employeeNumber,
        @NotNull @Valid PersonalInfoRequest personal,
        @NotNull @Valid EmploymentInfoRequest employment,
        GovernmentIdsRequest governmentIds,
        @Valid CompensationRateRequest initialCompensation) {
}
