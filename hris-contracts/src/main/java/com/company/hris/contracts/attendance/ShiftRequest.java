package com.company.hris.contracts.attendance;

import java.time.LocalTime;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * A shift template. An end time at or before the start time means the shift ends the next day.
 * {@code breakStart} is required when {@code breakMinutes} is above zero; the break is unpaid.
 */
public record ShiftRequest(
        @NotBlank @Size(max = 20) @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "letters, digits, - and _ only") String code,
        @NotBlank @Size(max = 120) String name,
        @NotNull LocalTime startTime,
        @NotNull LocalTime endTime,
        LocalTime breakStart,
        @Min(0) @Max(240) int breakMinutes,
        @Min(0) @Max(60) int graceMinutes,
        boolean active,
        Long version) {
}
