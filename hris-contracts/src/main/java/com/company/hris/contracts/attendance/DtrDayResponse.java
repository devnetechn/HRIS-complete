package com.company.hris.contracts.attendance;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * One day of a daily time record. Minute fields are zero when they do not apply.
 * {@code overtimeMinutes} is time worked after the shift end; payroll pays only approved overtime.
 * {@code leaveCode} and {@code leaveDays} (1 or 0.5) are set when an approved leave covers the day.
 * {@code approvedOvertimeMinutes} is the overtime approved for payroll (0 when none).
 */
public record DtrDayResponse(LocalDate date, DtrStatus status, boolean restDay, HolidayType holidayType,
                             String holidayName, String shiftCode, LocalTime shiftStart, LocalTime shiftEnd,
                             Instant timeIn, Instant timeOut, int punchCount, int regularMinutes, int lateMinutes,
                             int undertimeMinutes, int overtimeMinutes, int nightRegularMinutes,
                             int nightOvertimeMinutes, String leaveCode, BigDecimal leaveDays, boolean leavePaid,
                             int approvedOvertimeMinutes) {
}
