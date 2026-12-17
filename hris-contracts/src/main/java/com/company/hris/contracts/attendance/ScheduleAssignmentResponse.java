package com.company.hris.contracts.attendance;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record ScheduleAssignmentResponse(UUID id, UUID shiftId, String shiftCode, String shiftName,
                                         LocalTime startTime, LocalTime endTime, List<DayOfWeek> restDays,
                                         LocalDate effectiveFrom, LocalDate effectiveTo, String reason,
                                         String recordedBy, Instant recordedAt) {
}
