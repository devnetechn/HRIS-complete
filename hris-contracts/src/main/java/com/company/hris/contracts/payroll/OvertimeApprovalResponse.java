package com.company.hris.contracts.payroll;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record OvertimeApprovalResponse(UUID id, UUID employeeId, LocalDate workDate, int approvedMinutes,
                                       String reason, String approvedBy, Instant approvedAt) {
}
