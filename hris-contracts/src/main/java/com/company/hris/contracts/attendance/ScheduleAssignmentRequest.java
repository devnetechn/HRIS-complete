package com.company.hris.contracts.attendance;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Assigns a shift and weekly rest days from a date onward. The previous assignment is closed. */
public record ScheduleAssignmentRequest(
        @NotNull java.util.UUID shiftId,
        @NotNull @Size(max = 6, message = "at least one work day is required") Set<DayOfWeek> restDays,
        @NotNull LocalDate effectiveFrom,
        @NotBlank @Size(max = 300) String reason) {
}
