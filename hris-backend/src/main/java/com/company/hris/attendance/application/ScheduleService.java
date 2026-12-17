package com.company.hris.attendance.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.attendance.domain.EmployeeSchedule;
import com.company.hris.attendance.domain.RestDays;
import com.company.hris.attendance.domain.Shift;
import com.company.hris.attendance.infrastructure.EmployeeScheduleRepository;
import com.company.hris.attendance.infrastructure.ShiftRepository;
import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.attendance.ScheduleAssignmentRequest;
import com.company.hris.contracts.attendance.ScheduleAssignmentResponse;
import com.company.hris.employee.application.EmployeeDirectory;
import com.company.hris.employee.application.EmployeeDirectory.EmployedPeriod;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

/**
 * Effective-dated shift and rest-day assignments. A new assignment closes the current one on the day
 * before it starts. Assignments are never edited or deleted.
 */
@Service
public class ScheduleService {

    private final EmployeeScheduleRepository schedules;
    private final ShiftRepository shifts;
    private final EmployeeDirectory employees;
    private final UserDirectory userDirectory;
    private final AuditService audit;
    private final Clock clock;

    public ScheduleService(EmployeeScheduleRepository schedules, ShiftRepository shifts, EmployeeDirectory employees,
                           UserDirectory userDirectory, AuditService audit, Clock clock) {
        this.schedules = schedules;
        this.shifts = shifts;
        this.employees = employees;
        this.userDirectory = userDirectory;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ScheduleAssignmentResponse> list(UUID employeeId) {
        requireEmployee(employeeId);
        List<EmployeeSchedule> history = schedules.findForEmployee(employeeId);
        Map<UUID, String> usernames = userDirectory.usernames(
                history.stream().map(EmployeeSchedule::getRecordedBy).toList());
        return history.stream().map(s -> toResponse(s, usernames)).toList();
    }

    @Transactional
    public ScheduleAssignmentResponse assign(UUID employeeId, ScheduleAssignmentRequest request) {
        requireEmployee(employeeId);
        Shift shift = shifts.findById(request.shiftId()).orElseThrow(() -> new NotFoundException("Shift"));
        if (!shift.isActive()) {
            throw new BusinessRuleException("INACTIVE_SHIFT", "This shift is inactive and cannot be assigned.");
        }
        int mask;
        try {
            mask = RestDays.toMask(request.restDays());
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("INVALID_REST_DAYS", e.getMessage());
        }
        List<EmployedPeriod> periods = employees.employedPeriods(employeeId);
        if (!periods.isEmpty() && request.effectiveFrom().isBefore(periods.getFirst().start())) {
            throw new BusinessRuleException("INVALID_DATE", "A schedule cannot start before the hire date ("
                    + periods.getFirst().start() + ").");
        }
        List<EmployeeSchedule> history = schedules.findForEmployee(employeeId);
        if (!history.isEmpty()) {
            EmployeeSchedule latest = history.getFirst();
            if (!request.effectiveFrom().isAfter(latest.getEffectiveFrom())) {
                throw new BusinessRuleException("INVALID_DATE", "A new schedule must start after the current one ("
                        + latest.getEffectiveFrom() + "). Schedules cannot be back-dated or edited.");
            }
            if (latest.isOpen()) {
                latest.closeOn(request.effectiveFrom().minusDays(1));
                // Flush the closing update first: the no-overlap constraint is checked per row.
                schedules.flush();
            }
        }
        EmployeeSchedule schedule = schedules.saveAndFlush(new EmployeeSchedule(employeeId, shift, mask,
                request.effectiveFrom(), request.reason().trim(), CurrentUser.idOrNull(), clock.instant()));
        audit.record(AuditEvent.of("SCHEDULE_ASSIGNED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employeeId)
                .details(Map.of("shift", shift.getCode(), "restDays", RestDays.sortedList(mask).toString(),
                        "effectiveFrom", request.effectiveFrom().toString())));
        return toResponse(schedule, userDirectory.usernames(List.of(schedule.getRecordedBy())));
    }

    /** Assignments that touch the date range, for the DTR. */
    @Transactional(readOnly = true)
    public List<EmployeeSchedule> overlapping(UUID employeeId, LocalDate from, LocalDate to) {
        return schedules.findOverlapping(employeeId, from, to);
    }

    private void requireEmployee(UUID employeeId) {
        if (!employees.exists(employeeId)) {
            throw new NotFoundException("Employee");
        }
    }

    private static ScheduleAssignmentResponse toResponse(EmployeeSchedule s, Map<UUID, String> usernames) {
        Shift shift = s.getShift();
        return new ScheduleAssignmentResponse(s.getId(), shift.getId(), shift.getCode(), shift.getName(),
                shift.times().start(), shift.times().end(), RestDays.sortedList(s.getRestDayMask()),
                s.getEffectiveFrom(), s.getEffectiveTo(), s.getReason(),
                s.getRecordedBy() == null ? null : usernames.get(s.getRecordedBy()), s.getRecordedAt());
    }
}
