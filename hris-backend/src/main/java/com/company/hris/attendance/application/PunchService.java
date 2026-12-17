package com.company.hris.attendance.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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

import com.company.hris.attendance.domain.AttendancePunch;
import com.company.hris.attendance.domain.PunchVoid;
import com.company.hris.attendance.infrastructure.AttendancePunchRepository;
import com.company.hris.attendance.infrastructure.PunchVoidRepository;
import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.ConflictException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.config.HrisProperties;
import com.company.hris.contracts.attendance.ManualPunchRequest;
import com.company.hris.contracts.attendance.PunchResponse;
import com.company.hris.contracts.attendance.PunchSource;
import com.company.hris.employee.application.EmployeeDirectory;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

/**
 * Raw punches. Punches are never edited or deleted: a missing punch is added manually with a reason,
 * and a wrong one is voided with a reason. Both are audited.
 */
@Service
public class PunchService {

    static final Duration FUTURE_TOLERANCE = Duration.ofMinutes(5);

    private final AttendancePunchRepository punches;
    private final PunchVoidRepository voids;
    private final EmployeeDirectory employees;
    private final UserDirectory userDirectory;
    private final AuditService audit;
    private final Clock clock;
    private final ZoneId zone;
    private final TimeLock timeLock;

    public PunchService(AttendancePunchRepository punches, PunchVoidRepository voids, EmployeeDirectory employees,
                        UserDirectory userDirectory, AuditService audit, Clock clock, HrisProperties properties,
                        TimeLock timeLock) {
        this.punches = punches;
        this.voids = voids;
        this.employees = employees;
        this.userDirectory = userDirectory;
        this.audit = audit;
        this.clock = clock;
        this.zone = properties.timezone();
        this.timeLock = timeLock;
    }

    @Transactional(readOnly = true)
    public List<PunchResponse> list(UUID employeeId, LocalDate from, LocalDate to) {
        requireEmployee(employeeId);
        DateRanges.require(from, to);
        List<AttendancePunch> found = punches.findInRange(employeeId, from.atStartOfDay(zone).toInstant(),
                to.plusDays(1).atStartOfDay(zone).toInstant());
        Map<UUID, PunchVoid> voided = voidsFor(found);
        List<UUID> users = new ArrayList<>(found.stream().map(AttendancePunch::getRecordedBy).toList());
        voided.values().forEach(v -> users.add(v.getVoidedBy()));
        Map<UUID, String> usernames = userDirectory.usernames(users);
        return found.stream().map(p -> toResponse(p, voided.get(p.getId()), usernames)).toList();
    }

    /** Non-voided punches in [from, to), for the DTR. */
    @Transactional(readOnly = true)
    public List<AttendancePunch> counted(UUID employeeId, Instant from, Instant to) {
        List<AttendancePunch> found = punches.findInRange(employeeId, from, to);
        Map<UUID, PunchVoid> voided = voidsFor(found);
        return found.stream().filter(p -> !voided.containsKey(p.getId())).toList();
    }

    @Transactional
    public PunchResponse addManual(UUID employeeId, ManualPunchRequest request) {
        requireEmployee(employeeId);
        Instant time = request.punchTime().withSecond(0).withNano(0).atZone(zone).toInstant();
        if (time.isAfter(clock.instant().plus(FUTURE_TOLERANCE))) {
            throw new BusinessRuleException("FUTURE_PUNCH", "A punch cannot be in the future.");
        }
        timeLock.requireOpenForPunch(employeeId, time);
        if (punches.existsByEmployeeIdAndPunchTimeAndTypeAndSource(employeeId, time, request.type(),
                PunchSource.MANUAL)) {
            throw new ConflictException("DUPLICATE_PUNCH", "A manual punch of this type already exists at this time.");
        }
        AttendancePunch punch = punches.saveAndFlush(AttendancePunch.manual(employeeId, time, request.type(),
                request.punchTime().toString(), request.reason().trim(), CurrentUser.idOrNull(), clock.instant()));
        audit.record(AuditEvent.of("PUNCH_ADDED_MANUALLY", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employeeId)
                .details(Map.of("punchId", punch.getId().toString(), "punchTime", request.punchTime().toString(),
                        "type", request.type().name(), "reason", punch.getReason())));
        return toResponse(punch, null, userDirectory.usernames(List.of(punch.getRecordedBy())));
    }

    @Transactional
    public PunchResponse voidPunch(UUID employeeId, UUID punchId, String reason) {
        AttendancePunch punch = punches.findById(punchId)
                .filter(p -> p.getEmployeeId().equals(employeeId))
                .orElseThrow(() -> new NotFoundException("Punch"));
        if (voids.existsById(punchId)) {
            throw new ConflictException("ALREADY_VOIDED", "This punch is already voided.");
        }
        timeLock.requireOpenForPunch(employeeId, punch.getPunchTime());
        PunchVoid voided = voids.saveAndFlush(new PunchVoid(punchId, reason.trim(), CurrentUser.idOrNull(),
                clock.instant()));
        audit.record(AuditEvent.of("PUNCH_VOIDED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employeeId)
                .details(Map.of("punchId", punchId.toString(), "punchTime", punch.getPunchTime().toString(),
                        "source", punch.getSource().name(), "reason", voided.getReason())));
        return toResponse(punch, voided, userDirectory.usernames(List.of(punch.getRecordedBy(), voided.getVoidedBy())));
    }

    private Map<UUID, PunchVoid> voidsFor(List<AttendancePunch> found) {
        if (found.isEmpty()) {
            return Map.of();
        }
        return voids.findByPunchIdIn(found.stream().map(AttendancePunch::getId).toList()).stream()
                .collect(Collectors.toMap(PunchVoid::getId, Function.identity()));
    }

    private void requireEmployee(UUID employeeId) {
        if (!employees.exists(employeeId)) {
            throw new NotFoundException("Employee");
        }
    }

    private static PunchResponse toResponse(AttendancePunch p, PunchVoid v, Map<UUID, String> usernames) {
        return new PunchResponse(p.getId(), p.getPunchTime(), p.getType(), p.getSource(), p.getReason(),
                name(p.getRecordedBy(), usernames), p.getRecordedAt(), v != null,
                v == null ? null : v.getReason(), v == null ? null : name(v.getVoidedBy(), usernames),
                v == null ? null : v.getVoidedAt());
    }

    private static String name(UUID userId, Map<UUID, String> usernames) {
        return userId == null ? null : usernames.get(userId);
    }
}
