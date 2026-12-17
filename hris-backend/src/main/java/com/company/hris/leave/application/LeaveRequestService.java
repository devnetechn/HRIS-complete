package com.company.hris.leave.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Limit;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.attendance.application.HolidayService;
import com.company.hris.attendance.application.ScheduleService;
import com.company.hris.attendance.domain.EmployeeSchedule;
import com.company.hris.attendance.domain.Holiday;
import com.company.hris.attendance.domain.RestDays;
import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.ConflictException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.attendance.HolidayType;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.leave.FileLeaveRequest;
import com.company.hris.contracts.leave.LeaveActionRequest;
import com.company.hris.contracts.leave.LeaveEntryType;
import com.company.hris.contracts.leave.LeavePreviewResponse;
import com.company.hris.contracts.leave.LeaveRequestResponse;
import com.company.hris.contracts.leave.LeaveStatus;
import com.company.hris.employee.application.EmployeeDirectory;
import com.company.hris.employee.application.EmployeeDirectory.EmployedPeriod;
import com.company.hris.employee.application.EmployeeDirectory.EmployeeRef;
import com.company.hris.leave.domain.LeaveDayCounter;
import com.company.hris.leave.domain.LeaveDayCounter.DayFacts;
import com.company.hris.leave.domain.LeaveDayCounter.LeaveDate;
import com.company.hris.leave.domain.LeaveDayCounter.LeaveRuleException;
import com.company.hris.leave.domain.LeaveLedgerEntry;
import com.company.hris.leave.domain.LeaveRequest;
import com.company.hris.leave.domain.LeaveType;
import com.company.hris.leave.infrastructure.LeaveDayStore;
import com.company.hris.leave.infrastructure.LeaveDayStore.ApprovedDay;
import com.company.hris.leave.infrastructure.LeaveLedgerRepository;
import com.company.hris.leave.infrastructure.LeaveRequestRepository;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

/**
 * Filing and deciding leave. The days a leave takes are counted from the employee's schedule and the
 * holiday calendar when it is filed, and kept with it. Approving a balance-tracked leave deducts its
 * days from the ledger; cancelling an approved one gives them back. Every step is audited.
 */
@Service
public class LeaveRequestService {

    static final int SEARCH_LIMIT = 500;

    private final LeaveRequestRepository requests;
    private final LeaveLedgerRepository ledger;
    private final LeaveDayStore store;
    private final LeaveTypeService types;
    private final LeaveBalanceService balances;
    private final EmployeeDirectory employees;
    private final ScheduleService schedules;
    private final HolidayService holidays;
    private final UserDirectory userDirectory;
    private final AuditService audit;
    private final Clock clock;

    public LeaveRequestService(LeaveRequestRepository requests, LeaveLedgerRepository ledger, LeaveDayStore store,
                               LeaveTypeService types, LeaveBalanceService balances, EmployeeDirectory employees,
                               ScheduleService schedules, HolidayService holidays, UserDirectory userDirectory,
                               AuditService audit, Clock clock) {
        this.requests = requests;
        this.ledger = ledger;
        this.store = store;
        this.types = types;
        this.balances = balances;
        this.employees = employees;
        this.schedules = schedules;
        this.holidays = holidays;
        this.userDirectory = userDirectory;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reading

    @Transactional(readOnly = true)
    public List<LeaveRequestResponse> search(LeaveStatus status, UUID employeeId, Integer year) {
        LocalDate from = LocalDate.of(2000, 1, 1);
        LocalDate to = LocalDate.of(2100, 12, 31);
        if (year != null) {
            LeaveBalanceService.requireYear(year);
            from = LocalDate.of(year, 1, 1);
            to = LocalDate.of(year, 12, 31);
        }
        return toResponses(requests.search(status, employeeId, from, to, Limit.of(SEARCH_LIMIT)));
    }

    @Transactional(readOnly = true)
    public LeaveRequestResponse get(UUID id) {
        return toResponses(List.of(load(id))).getFirst();
    }

    /** Approved leave days in [from, to] by date, for the time record. */
    @Transactional(readOnly = true)
    public Map<LocalDate, ApprovedDay> approvedDays(UUID employeeId, LocalDate from, LocalDate to) {
        return store.approvedDays(employeeId, from, to).stream()
                .collect(Collectors.toMap(ApprovedDay::date, Function.identity(), (a, b) -> a));
    }

    // ------------------------------------------------------------------ filing

    @Transactional(readOnly = true)
    public LeavePreviewResponse preview(UUID employeeId, FileLeaveRequest request) {
        Plan plan = plan(employeeId, request);
        BigDecimal available = plan.type().isTracksBalance()
                ? balances.available(employeeId, plan.type().getId(), request.startDate().getYear()) : null;
        return new LeavePreviewResponse(plan.days(), plan.dates().stream().map(LeaveDate::date).toList(), available);
    }

    @Transactional
    public LeaveRequestResponse file(UUID employeeId, FileLeaveRequest request) {
        Plan plan = plan(employeeId, request);
        LeaveType type = plan.type();
        if (requests.existsLiveOverlap(employeeId, request.startDate(), request.endDate())) {
            throw new ConflictException("OVERLAPPING_LEAVE", "The employee already has a pending or approved leave "
                    + "on one of these dates.");
        }
        if (type.isTracksBalance()) {
            int year = request.startDate().getYear();
            store.lockBalance(employeeId, type.getId(), year);
            BigDecimal available = balances.available(employeeId, type.getId(), year);
            if (available.compareTo(plan.days()) < 0) {
                throw insufficient(type, year, available, plan.days());
            }
        }
        LeaveRequest leave = requests.saveAndFlush(new LeaveRequest(employeeId, type, request.startDate(),
                request.endDate(), request.halfDay(), plan.days(), request.reason().trim(), CurrentUser.idOrNull(),
                clock.instant()));
        store.insert(leave.getId(), plan.dates());
        record("LEAVE_FILED", leave, Map.of("reason", leave.getReason()));
        return get(leave.getId());
    }

    private record Plan(LeaveType type, List<LeaveDate> dates, BigDecimal days) {
    }

    private Plan plan(UUID employeeId, FileLeaveRequest request) {
        if (!employees.exists(employeeId)) {
            throw new NotFoundException("Employee");
        }
        LeaveType type = types.require(request.leaveTypeId());
        if (!type.isActive()) {
            throw new BusinessRuleException("INACTIVE_LEAVE_TYPE", "This leave type is inactive.");
        }
        if (request.halfDay() && !type.isAllowHalfDay()) {
            throw new BusinessRuleException("INVALID_HALF_DAY", type.getCode() + " cannot be filed as a half day.");
        }
        if (type.isTracksBalance() && request.startDate().getYear() != request.endDate().getYear()) {
            throw new BusinessRuleException("CROSSES_YEAR", "Credits are per calendar year, so file one leave up to "
                    + "December 31 and another from January 1.");
        }
        try {
            List<LeaveDate> dates = LeaveDayCounter.count(request.startDate(), request.endDate(), request.halfDay(),
                    type.getCountBasis(), facts(employeeId, request.startDate(), request.endDate()));
            return new Plan(type, dates, LeaveDayCounter.total(dates));
        } catch (LeaveRuleException e) {
            throw new BusinessRuleException(e.code(), e.getMessage());
        }
    }

    private Function<LocalDate, DayFacts> facts(UUID employeeId, LocalDate from, LocalDate to) {
        if (to.isBefore(from) || to.isAfter(from.plusDays(LeaveDayCounter.MAX_SPAN_DAYS))) {
            // the counter reports the range error before asking for any date
            return date -> new DayFacts(false, false, false, false);
        }
        List<EmployedPeriod> periods = employees.employedPeriods(employeeId);
        List<EmployeeSchedule> assignments = schedules.overlapping(employeeId, from, to);
        Map<LocalDate, HolidayType> holidayTypes = new HashMap<>();
        for (Holiday h : holidays.between(from, to)) {
            holidayTypes.put(h.getDate(), h.getType());
        }
        return date -> {
            EmployeeSchedule schedule = assignments.stream().filter(s -> s.covers(date)).findFirst().orElse(null);
            HolidayType holiday = holidayTypes.get(date);
            return new DayFacts(periods.stream().anyMatch(p -> p.contains(date)), schedule != null,
                    schedule != null && RestDays.isRestDay(schedule.getRestDayMask(), date.getDayOfWeek()),
                    holiday == HolidayType.REGULAR || holiday == HolidayType.SPECIAL_NON_WORKING);
        };
    }

    // ------------------------------------------------------------------ decisions

    @Transactional
    public LeaveRequestResponse approve(UUID id, LeaveActionRequest action) {
        LeaveRequest leave = loadForAction(id, action);
        requirePending(leave);
        LeaveType type = leave.getLeaveType();
        if (type.isTracksBalance()) {
            int year = leave.getStartDate().getYear();
            store.lockBalance(leave.getEmployeeId(), type.getId(), year);
            BigDecimal balance = balances.ledgerBalance(leave.getEmployeeId(), type.getId(), year);
            if (balance.compareTo(leave.getDays()) < 0) {
                throw insufficient(type, year, balance, leave.getDays());
            }
            ledger.save(new LeaveLedgerEntry(leave.getEmployeeId(), type, year, LeaveEntryType.USED,
                    leave.getDays().negate(), leave.getId(), "Approved leave " + leave.getStartDate()
                    + (leave.getEndDate().equals(leave.getStartDate()) ? "" : " to " + leave.getEndDate()),
                    CurrentUser.idOrNull(), clock.instant()));
        }
        leave.approve(CurrentUser.idOrNull(), clock.instant(), note(action));
        requests.flush();
        record("LEAVE_APPROVED", leave, leave.getDecisionNote() == null ? Map.of()
                : Map.of("note", leave.getDecisionNote()));
        return get(id);
    }

    @Transactional
    public LeaveRequestResponse reject(UUID id, LeaveActionRequest action) {
        LeaveRequest leave = loadForAction(id, action);
        requirePending(leave);
        String note = requireNote(action, "Give the reason for rejecting the leave.");
        leave.reject(CurrentUser.idOrNull(), clock.instant(), note);
        requests.flush();
        record("LEAVE_REJECTED", leave, Map.of("note", note));
        return get(id);
    }

    /**
     * Cancels a pending or approved leave. Cancelling an approved leave needs the approve permission
     * and gives its days back to the balance.
     */
    @Transactional
    public LeaveRequestResponse cancel(UUID id, LeaveActionRequest action) {
        LeaveRequest leave = loadForAction(id, action);
        LeaveStatus before = leave.getStatus();
        if (before != LeaveStatus.PENDING && before != LeaveStatus.APPROVED) {
            throw new ConflictException("LEAVE_CLOSED", "This leave is already " + before.name().toLowerCase()
                    + ".");
        }
        if (before == LeaveStatus.APPROVED && !CurrentUser.hasPermission(PermissionCodes.LEAVE_APPROVE)) {
            throw new AccessDeniedException("Cancelling approved leave needs the approve permission.");
        }
        String reason = requireNote(action, "Give the reason for cancelling the leave.");
        LeaveType type = leave.getLeaveType();
        if (before == LeaveStatus.APPROVED && type.isTracksBalance()) {
            int year = leave.getStartDate().getYear();
            store.lockBalance(leave.getEmployeeId(), type.getId(), year);
            ledger.save(new LeaveLedgerEntry(leave.getEmployeeId(), type, year, LeaveEntryType.RESTORED,
                    leave.getDays(), leave.getId(), "Cancelled leave " + leave.getStartDate()
                    + (leave.getEndDate().equals(leave.getStartDate()) ? "" : " to " + leave.getEndDate()),
                    CurrentUser.idOrNull(), clock.instant()));
        }
        leave.cancel(CurrentUser.idOrNull(), clock.instant(), reason);
        requests.flush();
        record("LEAVE_CANCELLED", leave, Map.of("previousStatus", before.name(), "reason", reason));
        return get(id);
    }

    private LeaveRequest load(UUID id) {
        return requests.findWithType(id).orElseThrow(() -> new NotFoundException("Leave request"));
    }

    private LeaveRequest loadForAction(UUID id, LeaveActionRequest action) {
        LeaveRequest leave = load(id);
        ConflictException.requireVersion(action.version(), leave.getVersion());
        return leave;
    }

    private static void requirePending(LeaveRequest leave) {
        if (leave.getStatus() != LeaveStatus.PENDING) {
            throw new ConflictException("LEAVE_NOT_PENDING", "This leave is already "
                    + leave.getStatus().name().toLowerCase() + ".");
        }
    }

    private static String note(LeaveActionRequest action) {
        return action.note() == null || action.note().isBlank() ? null : action.note().trim();
    }

    private static String requireNote(LeaveActionRequest action, String message) {
        String note = note(action);
        if (note == null) {
            throw new BusinessRuleException("NOTE_REQUIRED", message);
        }
        return note;
    }

    private static BusinessRuleException insufficient(LeaveType type, int year, BigDecimal available,
                                                      BigDecimal needed) {
        return new BusinessRuleException("INSUFFICIENT_BALANCE", "Not enough " + type.getCode() + " credits for "
                + year + ": " + plain(available) + " day(s) available, " + plain(needed) + " needed.");
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private void record(String action, LeaveRequest leave, Map<String, Object> extra) {
        Map<String, Object> details = new HashMap<>(extra);
        details.put("leaveRequestId", leave.getId().toString());
        details.put("leaveType", leave.getLeaveType().getCode());
        details.put("startDate", leave.getStartDate().toString());
        details.put("endDate", leave.getEndDate().toString());
        details.put("days", leave.getDays().toPlainString());
        audit.record(AuditEvent.of(action, AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", leave.getEmployeeId())
                .details(details));
    }

    // ------------------------------------------------------------------ mapping

    private List<LeaveRequestResponse> toResponses(List<LeaveRequest> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, EmployeeRef> refs = employees.findAll(found.stream().map(LeaveRequest::getEmployeeId).toList());
        List<UUID> users = new ArrayList<>();
        for (LeaveRequest r : found) {
            users.add(r.getFiledBy());
            users.add(r.getDecidedBy());
            users.add(r.getCancelledBy());
        }
        Map<UUID, String> usernames = userDirectory.usernames(users.stream().filter(u -> u != null).toList());
        Map<UUID, List<LocalDate>> dates = store.datesFor(found.stream().map(LeaveRequest::getId).toList());
        return found.stream().map(r -> {
            EmployeeRef employee = refs.get(r.getEmployeeId());
            LeaveType type = r.getLeaveType();
            return new LeaveRequestResponse(r.getId(), r.getEmployeeId(),
                    employee == null ? null : employee.employeeNumber(), employee == null ? null : employee.name(),
                    type.getId(), type.getCode(), type.getName(), type.isPaid(), r.getStartDate(), r.getEndDate(),
                    r.isHalfDay(), r.getDays(), dates.getOrDefault(r.getId(), List.of()), r.getReason(), r.getStatus(),
                    name(r.getFiledBy(), usernames), r.getFiledAt(), name(r.getDecidedBy(), usernames),
                    r.getDecidedAt(), r.getDecisionNote(), name(r.getCancelledBy(), usernames), r.getCancelledAt(),
                    r.getCancelReason(), r.getVersion());
        }).toList();
    }

    private static String name(UUID userId, Map<UUID, String> usernames) {
        return userId == null ? null : usernames.get(userId);
    }
}
