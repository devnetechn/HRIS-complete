package com.company.hris.contracts.payroll;

import java.time.LocalDate;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record OvertimeApprovalRequest(
        @NotNull LocalDate workDate,
        @Min(1) @Max(1440) int approvedMinutes,
        @NotBlank @Size(max = 300) String reason) {
}
