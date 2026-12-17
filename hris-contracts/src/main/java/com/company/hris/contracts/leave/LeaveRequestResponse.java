package com.company.hris.contracts.leave;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record LeaveRequestResponse(UUID id, UUID employeeId, String employeeNumber, String employeeName,
                                   UUID leaveTypeId, String leaveTypeCode, String leaveTypeName, boolean paid,
                                   LocalDate startDate, LocalDate endDate, boolean halfDay, BigDecimal days,
                                   List<LocalDate> dates, String reason, LeaveStatus status, String filedBy,
                                   Instant filedAt, String decidedBy, Instant decidedAt, String decisionNote,
                                   String cancelledBy, Instant cancelledAt, String cancelReason, long version) {
}
