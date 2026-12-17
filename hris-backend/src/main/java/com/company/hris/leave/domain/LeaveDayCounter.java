package com.company.hris.leave.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.company.hris.contracts.leave.LeaveCountBasis;

/**
 * Decides which dates a leave takes and how many days it counts. Plain Java so every rule is unit
 * tested.
 *
 * <ul>
 *   <li>Every date must fall inside an employment period.</li>
 *   <li>Work-day leave: every date needs a schedule. Rest days and regular or special non-working
 *       holidays are skipped. A special working holiday is a work day.</li>
 *   <li>Calendar-day leave: every date counts, with or without a schedule.</li>
 *   <li>A half day is allowed only for a single counted date.</li>
 * </ul>
 */
public final class LeaveDayCounter {

    public static final int MAX_SPAN_DAYS = 366;
    private static final BigDecimal HALF = new BigDecimal("0.5");

    private LeaveDayCounter() {
    }

    /** The schedule facts of one date. */
    public record DayFacts(boolean employed, boolean scheduled, boolean restDay, boolean nonWorkingHoliday) {
    }

    public record LeaveDate(LocalDate date, BigDecimal days) {
    }

    /** Thrown with a code and a message the user can act on. */
    public static final class LeaveRuleException extends RuntimeException {

        private final String code;

        LeaveRuleException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    public static List<LeaveDate> count(LocalDate start, LocalDate end, boolean halfDay, LeaveCountBasis basis,
                                        Function<LocalDate, DayFacts> facts) {
        if (end.isBefore(start)) {
            throw new LeaveRuleException("INVALID_RANGE", "The end date is before the start date.");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_SPAN_DAYS) {
            throw new LeaveRuleException("INVALID_RANGE", "A leave cannot be longer than " + MAX_SPAN_DAYS
                    + " days. File it in parts.");
        }
        if (halfDay && !start.equals(end)) {
            throw new LeaveRuleException("INVALID_HALF_DAY", "A half-day leave must start and end on the same date.");
        }
        List<LeaveDate> dates = new ArrayList<>();
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            DayFacts day = facts.apply(date);
            if (!day.employed()) {
                throw new LeaveRuleException("NOT_EMPLOYED", "The employee is not employed on " + date + ".");
            }
            if (basis == LeaveCountBasis.CALENDAR_DAYS) {
                dates.add(new LeaveDate(date, BigDecimal.ONE));
                continue;
            }
            if (!day.scheduled()) {
                throw new LeaveRuleException("NO_SCHEDULE", "The employee has no schedule on " + date
                        + ", so work days cannot be counted. Assign a schedule first.");
            }
            if (!day.restDay() && !day.nonWorkingHoliday()) {
                dates.add(new LeaveDate(date, BigDecimal.ONE));
            }
        }
        if (dates.isEmpty()) {
            throw new LeaveRuleException("NO_WORK_DAYS",
                    "The dates are all rest days or holidays, so the leave would take no days.");
        }
        if (halfDay) {
            return List.of(new LeaveDate(dates.getFirst().date(), HALF));
        }
        return List.copyOf(dates);
    }

    public static BigDecimal total(List<LeaveDate> dates) {
        return dates.stream().map(LeaveDate::days).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
