package com.company.hris.attendance.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * The clock times of a shift. An end time at or before the start time means the shift ends on the
 * next day. The unpaid break, when present, must lie strictly inside the shift.
 */
public record ShiftTimes(LocalTime start, LocalTime end, LocalTime breakStart, int breakMinutes, int graceMinutes) {

    public static final int MAX_SPAN_MINUTES = 16 * 60;

    public ShiftTimes {
        if (start == null || end == null) {
            throw new IllegalArgumentException("Start and end times are required.");
        }
        start = start.withSecond(0).withNano(0);
        end = end.withSecond(0).withNano(0);
        breakStart = breakStart == null ? null : breakStart.withSecond(0).withNano(0);
        if (breakMinutes < 0 || graceMinutes < 0) {
            throw new IllegalArgumentException("Break and grace minutes cannot be negative.");
        }
        if ((breakStart == null) != (breakMinutes == 0)) {
            throw new IllegalArgumentException("Give both a break start and break minutes, or neither.");
        }
        int span = minutesBetween(start, end);
        if (span > MAX_SPAN_MINUTES) {
            throw new IllegalArgumentException("A shift cannot be longer than 16 hours.");
        }
        if (breakStart != null) {
            int offset = minutesBetween(start, breakStart) % (24 * 60);
            if (breakStart.equals(start) || offset + breakMinutes >= span) {
                throw new IllegalArgumentException("The break must start after the shift starts and end before it ends.");
            }
        }
        if (graceMinutes >= span - breakMinutes) {
            throw new IllegalArgumentException("The grace period must be shorter than the shift.");
        }
    }

    /** Minutes from {@code from} forward to {@code to}; equal times count as a full day. */
    private static int minutesBetween(LocalTime from, LocalTime to) {
        int diff = (to.toSecondOfDay() - from.toSecondOfDay()) / 60;
        return diff <= 0 ? diff + 24 * 60 : diff;
    }

    public boolean overnight() {
        return !end.isAfter(start);
    }

    public int spanMinutes() {
        return minutesBetween(start, end);
    }

    /** Paid minutes of a full shift: the span less the break. */
    public int scheduledMinutes() {
        return spanMinutes() - breakMinutes;
    }

    public LocalDateTime startOn(LocalDate workDate) {
        return workDate.atTime(start);
    }

    public LocalDateTime endOn(LocalDate workDate) {
        return startOn(workDate).plusMinutes(spanMinutes());
    }

    /** Start of the break on the given work date, or null when the shift has none. */
    public LocalDateTime breakStartOn(LocalDate workDate) {
        if (breakStart == null) {
            return null;
        }
        int offset = minutesBetween(start, breakStart) % (24 * 60);
        return startOn(workDate).plusMinutes(offset);
    }

    /** True when every value that affects a DTR is the same. */
    public boolean sameRulesAs(ShiftTimes other) {
        return start.equals(other.start) && end.equals(other.end) && breakMinutes == other.breakMinutes
                && graceMinutes == other.graceMinutes && java.util.Objects.equals(breakStart, other.breakStart);
    }
}
