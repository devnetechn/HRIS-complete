package com.company.hris.attendance.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.attendance.domain.DtrCalculator;
import com.company.hris.attendance.domain.DtrCalculator.DayPlan;
import com.company.hris.attendance.domain.DtrCalculator.LeaveDay;
import com.company.hris.attendance.domain.DtrCalculator.Punch;
import com.company.hris.attendance.domain.EmployeeSchedule;
import com.company.hris.attendance.domain.Holiday;
import com.company.hris.attendance.domain.OvertimeApproval;
import com.company.hris.attendance.domain.RestDays;
import com.company.hris.attendance.infrastructure.OvertimeApprovalRepository;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.config.HrisProperties;
import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.attendance.DtrResponse;
import com.company.hris.employee.application.EmployeeDirectory;
import com.company.hris.employee.application.EmployeeDirectory.EmployedPeriod;
import com.company.hris.employee.application.EmployeeDirectory.EmployeeRef;
import com.company.hris.leave.application.LeaveRequestService;
import com.company.hris.leave.infrastructure.LeaveDayStore.ApprovedDay;

/** Builds an employee's daily time record from schedules, holidays, approved leave and non-voided punches. */
@Service
public class DtrService {

    private final EmployeeDirectory employees;
    private final ScheduleService schedules;
    private final HolidayService holidays;
    private final PunchService punches;
    private final LeaveRequestService leave;
    private final OvertimeApprovalRepository overtime;
    private final Clock clock;
    private final ZoneId zone;

    public DtrService(EmployeeDirectory employees, ScheduleService schedules, HolidayService holidays,
                      PunchService punches, LeaveRequestService leave, OvertimeApprovalRepository overtime,
                      Clock clock, HrisProperties properties) {
        this.employees = employees;
        this.schedules = schedules;
        this.holidays = holidays;
        this.punches = punches;
        this.leave = leave;
        this.overtime = overtime;
        this.clock = clock;
        this.zone = properties.timezone();
    }

    @Transactional(readOnly = true)
    public DtrResponse dtr(UUID employeeId, LocalDate from, LocalDate to) {
        EmployeeRef employee = employees.find(employeeId).orElseThrow(() -> new NotFoundException("Employee"));
        DateRanges.require(from, to);
        LocalDate lookAhead = to.plusDays(1);

        List<EmployedPeriod> periods = employees.employedPeriods(employeeId);
        List<EmployeeSchedule> assignments = schedules.overlapping(employeeId, from, lookAhead);
        Map<LocalDate, Holiday> holidayByDate = holidays.between(from, lookAhead).stream()
                .collect(Collectors.toMap(Holiday::getDate, Function.identity()));
        Map<LocalDate, ApprovedDay> leaveByDate = leave.approvedDays(employeeId, from, lookAhead);

        List<DayPlan> plans = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(lookAhead); date = date.plusDays(1)) {
            LocalDate day = date;
            EmployeeSchedule schedule = assignments.stream().filter(s -> s.covers(day)).findFirst().orElse(null);
            Holiday holiday = holidayByDate.get(day);
            boolean employed = periods.stream().anyMatch(p -> p.contains(day));
            ApprovedDay onLeave = leaveByDate.get(day);
            plans.add(new DayPlan(day,
                    schedule == null ? null : schedule.getShift().times(),
                    schedule == null ? null : schedule.getShift().getCode(),
                    schedule != null && RestDays.isRestDay(schedule.getRestDayMask(), day.getDayOfWeek()),
                    holiday == null ? null : holiday.getType(),
                    holiday == null ? null : holiday.getName(),
                    employed,
                    onLeave == null ? null : new LeaveDay(onLeave.typeCode(), onLeave.days(), onLeave.paid())));
        }

        // Windows reach at most 4 hours before the first date and about a day past the last one.
        List<Punch> counted = punches.counted(employeeId,
                        from.minusDays(1).atStartOfDay(zone).toInstant(),
                        to.plusDays(3).atStartOfDay(zone).toInstant()).stream()
                .map(p -> new Punch(p.getPunchTime(), p.getType()))
                .toList();

        Map<LocalDate, Integer> approvedOvertime = overtime
                .findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(employeeId, from, to).stream()
                .collect(Collectors.toMap(OvertimeApproval::getWorkDate, OvertimeApproval::getApprovedMinutes));
        List<DtrDayResponse> days = DtrCalculator.compute(plans, counted, zone, clock.instant()).stream()
                .map(d -> withApprovedOvertime(d, approvedOvertime.getOrDefault(d.date(), 0)))
                .toList();
        return new DtrResponse(employee.id(), employee.employeeNumber(), employee.name(), from, to, days,
                DtrCalculator.totals(days));
    }

    /** The approval never exceeds what the record shows, even if punches were voided after approving. */
    private static DtrDayResponse withApprovedOvertime(DtrDayResponse d, int approved) {
        if (approved == 0) {
            return d;
        }
        return new DtrDayResponse(d.date(), d.status(), d.restDay(), d.holidayType(), d.holidayName(), d.shiftCode(),
                d.shiftStart(), d.shiftEnd(), d.timeIn(), d.timeOut(), d.punchCount(), d.regularMinutes(),
                d.lateMinutes(), d.undertimeMinutes(), d.overtimeMinutes(), d.nightRegularMinutes(),
                d.nightOvertimeMinutes(), d.leaveCode(), d.leaveDays(), d.leavePaid(),
                Math.min(approved, d.overtimeMinutes()));
    }
}
