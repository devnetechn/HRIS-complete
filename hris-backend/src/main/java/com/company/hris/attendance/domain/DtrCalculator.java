package com.company.hris.attendance.domain;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.attendance.DtrStatus;
import com.company.hris.contracts.attendance.DtrTotals;
import com.company.hris.contracts.attendance.HolidayType;
import com.company.hris.contracts.attendance.PunchType;

/**
 * Computes daily time records from raw punches. Plain Java with no Spring or database, so every
 * rule is covered by unit tests.
 *
 * <h2>Rules</h2>
 * <ul>
 *   <li>Each work date owns the punches from 4 hours before its shift start up to the start of the next
 *       date's window, so a night shift's time-out after midnight belongs to the date the shift began.
 *       Dates without a schedule use midnight to midnight.</li>
 *   <li>Time-in is the first punch of the window and time-out the last. Punches less than
 *       {@value #DUPLICATE_TAP_MINUTES} minutes after the first count as the same tap.</li>
 *   <li>Seconds are ignored. Arriving within the shift's grace period counts as on time.</li>
 *   <li>Regular minutes are minutes worked inside the shift, less the unpaid break. Late and undertime
 *       are the scheduled minutes missed at the start and the end; they apply only to ordinary work
 *       days (special working holidays included).</li>
 *   <li>Overtime is time worked after the shift end. Arriving early does not count.</li>
 *   <li>Night minutes fall between 22:00 and 06:00 (Labor Code, Art. 86), split into regular and
 *       overtime.</li>
 *   <li>A full-day approved leave on a work day without punches shows as on leave instead of absent.
 *       A half-day leave does not change the status or the minutes; the leave days are shown beside
 *       them so payroll can offset the undertime or absence.</li>
 * </ul>
 */
public final class DtrCalculator {

    public static final int DUPLICATE_TAP_MINUTES = 5;
    static final int WINDOW_LEAD_HOURS = 4;
    private static final int NIGHT_START_HOUR = 22;
    private static final int NIGHT_END_HOUR = 6;

    private DtrCalculator() {
    }

    /**
     * The schedule facts of one date.
     *
     * @param shift null when the employee has no schedule assignment on this date
     */
    public record DayPlan(LocalDate date, ShiftTimes shift, String shiftCode, boolean restDay,
                          HolidayType holidayType, String holidayName, boolean employed, LeaveDay leave) {

        public DayPlan(LocalDate date, ShiftTimes shift, String shiftCode, boolean restDay, HolidayType holidayType,
                       String holidayName, boolean employed) {
            this(date, shift, shiftCode, restDay, holidayType, holidayName, employed, null);
        }
    }

    /** An approved leave covering a date: {@code days} is 1 or 0.5. */
    public record LeaveDay(String code, BigDecimal days, boolean paid) {

        public boolean fullDay() {
            return days.compareTo(BigDecimal.ONE) >= 0;
        }
    }

    public record Punch(Instant time, PunchType type) {
    }

    /**
     * @param plans   consecutive dates; the last entry is used only to bound the previous date's window
     *                and is not returned
     * @param punches the employee's non-voided punches covering the plans' windows, any order
     * @param now     the current instant, to tell unfinished days from absences
     */
    public static List<DtrDayResponse> compute(List<DayPlan> plans, List<Punch> punches, ZoneId zone, Instant now) {
        if (plans.size() < 2) {
            throw new IllegalArgumentException("plans must include one look-ahead date");
        }
        List<Punch> sorted = punches.stream().sorted(Comparator.comparing(Punch::time)).toList();
        LocalDateTime nowLocal = LocalDateTime.ofInstant(now, zone);
        List<DtrDayResponse> days = new ArrayList<>(plans.size() - 1);
        for (int i = 0; i < plans.size() - 1; i++) {
            DayPlan plan = plans.get(i);
            LocalDateTime windowStart = windowStart(plan);
            LocalDateTime windowEnd = windowStart(plans.get(i + 1));
            List<Punch> inWindow = sorted.stream()
                    .filter(p -> {
                        LocalDateTime t = LocalDateTime.ofInstant(p.time(), zone);
                        return !t.isBefore(windowStart) && t.isBefore(windowEnd);
                    })
                    .toList();
            days.add(computeDay(plan, inWindow, zone, !windowEnd.isAfter(nowLocal)));
        }
        return days;
    }

    public static LocalDateTime windowStart(DayPlan plan) {
        return plan.shift() == null
                ? plan.date().atStartOfDay()
                : plan.shift().startOn(plan.date()).minusHours(WINDOW_LEAD_HOURS);
    }

    private static DtrDayResponse computeDay(DayPlan plan, List<Punch> punches, ZoneId zone, boolean dayEnded) {
        Punch first = punches.isEmpty() ? null : punches.getFirst();
        Punch last = punches.isEmpty() ? null : punches.getLast();
        boolean complete = first != null
                && Duration.between(first.time(), last.time()).toMinutes() >= DUPLICATE_TAP_MINUTES;

        Instant timeIn = null;
        Instant timeOut = null;
        if (complete) {
            timeIn = first.time();
            timeOut = last.time();
        } else if (first != null) {
            if (first.type() == PunchType.OUT) {
                timeOut = first.time();
            } else {
                timeIn = first.time();
            }
        }

        ShiftTimes shift = plan.shift();
        boolean nonWorkingHoliday = plan.holidayType() == HolidayType.REGULAR
                || plan.holidayType() == HolidayType.SPECIAL_NON_WORKING;
        boolean ordinaryWorkDay = !plan.restDay() && !nonWorkingHoliday;

        DtrStatus status;
        if (!plan.employed()) {
            status = DtrStatus.NOT_EMPLOYED;
        } else if (shift == null) {
            status = DtrStatus.NO_SCHEDULE;
        } else if (complete) {
            status = nonWorkingHoliday ? DtrStatus.HOLIDAY_WORKED
                    : plan.restDay() ? DtrStatus.REST_DAY_WORKED : DtrStatus.PRESENT;
        } else if (first != null) {
            status = dayEnded ? DtrStatus.INCOMPLETE : DtrStatus.PENDING;
        } else if (nonWorkingHoliday) {
            status = DtrStatus.HOLIDAY;
        } else if (plan.restDay()) {
            status = DtrStatus.REST_DAY;
        } else if (plan.leave() != null && plan.leave().fullDay()) {
            status = DtrStatus.ON_LEAVE;
        } else {
            status = dayEnded ? DtrStatus.ABSENT : DtrStatus.PENDING;
        }

        Minutes minutes = new Minutes();
        boolean computeMinutes = complete && shift != null && plan.employed();
        if (computeMinutes) {
            LocalDateTime in = local(timeIn, zone);
            LocalDateTime out = local(timeOut, zone);
            computeMinutes(plan, shift, in, out, ordinaryWorkDay, minutes);
        }

        return new DtrDayResponse(plan.date(), status, plan.restDay(), plan.holidayType(), plan.holidayName(),
                shift == null ? null : plan.shiftCode(),
                shift == null ? null : shift.start(), shift == null ? null : shift.end(),
                timeIn, timeOut, punches.size(), minutes.regular, minutes.late, minutes.undertime,
                minutes.overtime, minutes.nightRegular, minutes.nightOvertime,
                plan.leave() == null ? null : plan.leave().code(),
                plan.leave() == null ? null : plan.leave().days(),
                plan.leave() != null && plan.leave().paid(), 0);
    }

    private static void computeMinutes(DayPlan plan, ShiftTimes shift, LocalDateTime in, LocalDateTime out,
                                       boolean ordinaryWorkDay, Minutes minutes) {
        LocalDateTime start = shift.startOn(plan.date());
        LocalDateTime end = shift.endOn(plan.date());
        LocalDateTime breakStart = shift.breakStartOn(plan.date());
        LocalDateTime breakEnd = breakStart == null ? null : breakStart.plusMinutes(shift.breakMinutes());

        LocalDateTime effectiveIn = in.isAfter(start) && !in.isAfter(start.plusMinutes(shift.graceMinutes()))
                ? start : in;

        for (LocalDateTime m = effectiveIn; m.isBefore(out); m = m.plusMinutes(1)) {
            boolean night = m.getHour() >= NIGHT_START_HOUR || m.getHour() < NIGHT_END_HOUR;
            if (!m.isBefore(start) && m.isBefore(end)) {
                if (!inBreak(m, breakStart, breakEnd)) {
                    minutes.regular++;
                    if (night) {
                        minutes.nightRegular++;
                    }
                }
            } else if (!m.isBefore(end)) {
                minutes.overtime++;
                if (night) {
                    minutes.nightOvertime++;
                }
            }
        }

        if (ordinaryWorkDay) {
            if (effectiveIn.isAfter(start)) {
                minutes.late = paidMinutes(start, min(effectiveIn, end), breakStart, breakEnd);
            }
            if (out.isBefore(end)) {
                // out is never before effectiveIn, so late and undertime cannot overlap
                minutes.undertime = paidMinutes(max(out, start), end, breakStart, breakEnd);
            }
        }
    }

    /** Minutes in [from, to) that are not part of the break. */
    private static int paidMinutes(LocalDateTime from, LocalDateTime to, LocalDateTime breakStart,
                                   LocalDateTime breakEnd) {
        if (!to.isAfter(from)) {
            return 0;
        }
        int total = (int) ChronoUnit.MINUTES.between(from, to);
        if (breakStart != null) {
            LocalDateTime overlapStart = max(from, breakStart);
            LocalDateTime overlapEnd = min(to, breakEnd);
            if (overlapEnd.isAfter(overlapStart)) {
                total -= (int) ChronoUnit.MINUTES.between(overlapStart, overlapEnd);
            }
        }
        return total;
    }

    private static boolean inBreak(LocalDateTime m, LocalDateTime breakStart, LocalDateTime breakEnd) {
        return breakStart != null && !m.isBefore(breakStart) && m.isBefore(breakEnd);
    }

    private static LocalDateTime local(Instant instant, ZoneId zone) {
        return LocalDateTime.ofInstant(instant, zone).truncatedTo(ChronoUnit.MINUTES);
    }

    private static LocalDateTime min(LocalDateTime a, LocalDateTime b) {
        return a.isBefore(b) ? a : b;
    }

    private static LocalDateTime max(LocalDateTime a, LocalDateTime b) {
        return a.isAfter(b) ? a : b;
    }

    public static DtrTotals totals(List<DtrDayResponse> days) {
        int present = 0, absent = 0, incomplete = 0, restWorked = 0, holidayWorked = 0;
        int regular = 0, late = 0, undertime = 0, overtime = 0, nightRegular = 0, nightOvertime = 0;
        BigDecimal paidLeave = BigDecimal.ZERO;
        BigDecimal unpaidLeave = BigDecimal.ZERO;
        for (DtrDayResponse day : days) {
            switch (day.status()) {
                case PRESENT -> present++;
                case ABSENT -> absent++;
                case INCOMPLETE -> incomplete++;
                case REST_DAY_WORKED -> restWorked++;
                case HOLIDAY_WORKED -> holidayWorked++;
                default -> {
                }
            }
            regular += day.regularMinutes();
            late += day.lateMinutes();
            undertime += day.undertimeMinutes();
            overtime += day.overtimeMinutes();
            nightRegular += day.nightRegularMinutes();
            nightOvertime += day.nightOvertimeMinutes();
            if (day.leaveDays() != null) {
                if (day.leavePaid()) {
                    paidLeave = paidLeave.add(day.leaveDays());
                } else {
                    unpaidLeave = unpaidLeave.add(day.leaveDays());
                }
            }
        }
        return new DtrTotals(present, absent, incomplete, restWorked, holidayWorked, regular, late, undertime,
                overtime, nightRegular, nightOvertime, paidLeave, unpaidLeave);
    }

    private static final class Minutes {
        int regular;
        int late;
        int undertime;
        int overtime;
        int nightRegular;
        int nightOvertime;
    }
}
