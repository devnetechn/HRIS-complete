package com.company.hris.attendance.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.company.hris.attendance.domain.DtrCalculator;
import com.company.hris.attendance.domain.DtrCalculator.DayPlan;
import com.company.hris.attendance.domain.EmployeeSchedule;
import com.company.hris.attendance.domain.ShiftTimes;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.config.HrisProperties;

/**
 * Time that a submitted, approved or finalized payroll was computed from cannot change, so the payroll
 * an approver checks is the payroll that is paid. The lock is per employee: only people with a pay record
 * in the run are locked. Plain SQL keeps the attendance module free of the payroll module's classes.
 */
@Component
public class TimeLock {

    private final JdbcTemplate jdbc;
    private final ScheduleService schedules;
    private final ZoneId zone;

    public TimeLock(JdbcTemplate jdbc, ScheduleService schedules, HrisProperties properties) {
        this.jdbc = jdbc;
        this.schedules = schedules;
        this.zone = properties.timezone();
    }

    /** Why the day cannot change, or empty when it can. */
    public Optional<String> lockMessage(UUID employeeId, LocalDate workDate) {
        List<String> found = jdbc.query("""
                select p.start_date, p.end_date, r.status
                from payroll_details d
                         join payroll_runs r on r.id = d.run_id
                         join payroll_periods p on p.id = r.period_id
                where d.employee_id = ?
                  and r.status in ('SUBMITTED', 'APPROVED', 'FINALIZED')
                  and ? between p.start_date and p.end_date
                order by p.start_date
                limit 1
                """, (rs, i) -> message(rs.getObject(1, LocalDate.class), rs.getObject(2, LocalDate.class),
                rs.getString(3)), employeeId, workDate);
        return found.stream().findFirst();
    }

    /** Why a punch at this time cannot be added or voided, or empty when it can. */
    public Optional<String> lockMessage(UUID employeeId, Instant punchTime) {
        return lockMessage(employeeId, workDate(employeeId, punchTime.atZone(zone).toLocalDateTime()));
    }

    /**
     * The date whose time record counts this punch, found the way the DTR finds it: each date's window
     * opens a few hours before its shift starts (midnight without a shift) and ends where the next opens.
     * So the out-punch of a night shift belongs to the day the shift started.
     */
    LocalDate workDate(UUID employeeId, LocalDateTime time) {
        LocalDate day = time.toLocalDate();
        List<EmployeeSchedule> assignments = schedules.overlapping(employeeId, day.minusDays(1), day.plusDays(2));
        LocalDate candidate = day.minusDays(1);
        LocalDateTime start = windowStart(assignments, candidate);
        for (LocalDate next = day; !next.isAfter(day.plusDays(2)); next = next.plusDays(1)) {
            LocalDateTime nextStart = windowStart(assignments, next);
            if (!time.isBefore(start) && time.isBefore(nextStart)) {
                return candidate;
            }
            candidate = next;
            start = nextStart;
        }
        return day;
    }

    private static LocalDateTime windowStart(List<EmployeeSchedule> assignments, LocalDate date) {
        ShiftTimes shift = assignments.stream().filter(s -> s.covers(date)).findFirst()
                .map(s -> s.getShift().times()).orElse(null);
        return DtrCalculator.windowStart(new DayPlan(date, shift, null, false, null, null, true));
    }

    public void requireOpen(UUID employeeId, LocalDate workDate) {
        lockMessage(employeeId, workDate).ifPresent(TimeLock::refuse);
    }

    public void requireOpenForPunch(UUID employeeId, Instant punchTime) {
        lockMessage(employeeId, punchTime).ifPresent(TimeLock::refuse);
    }

    private static void refuse(String message) {
        throw new BusinessRuleException("TIME_LOCKED", message);
    }

    static String message(LocalDate start, LocalDate end, String status) {
        String prefix = "Time for " + start + " to " + end + " is locked: payroll is "
                + status.toLowerCase(Locale.ROOT) + ". ";
        return "FINALIZED".equals(status)
                ? prefix + "Enter a correction as an adjustment in the next payroll."
                : prefix + "Ask Payroll to return it to draft first.";
    }
}
