package com.company.hris.attendance.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.attendance.domain.Shift;
import com.company.hris.attendance.domain.ShiftTimes;
import com.company.hris.attendance.infrastructure.ShiftRepository;
import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.ConflictException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.attendance.ShiftRequest;
import com.company.hris.contracts.attendance.ShiftResponse;

@Service
public class ShiftService {

    private final ShiftRepository shifts;
    private final AuditService audit;

    public ShiftService(ShiftRepository shifts, AuditService audit) {
        this.shifts = shifts;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ShiftResponse> list() {
        return shifts.findAllByOrderByCodeAsc().stream().map(ShiftService::toResponse).toList();
    }

    @Transactional
    public ShiftResponse create(ShiftRequest request) {
        String code = request.code().trim().toUpperCase();
        if (shifts.existsByCode(code)) {
            throw new ConflictException("DUPLICATE_SHIFT", "A shift with code " + code + " already exists.");
        }
        Shift shift = new Shift(code, request.name(), times(request));
        shift.rename(request.name(), request.active());
        shift = shifts.saveAndFlush(shift);
        audit.record(AuditEvent.of("SHIFT_CREATED", AuditOutcome.SUCCESS)
                .entity("SHIFT", shift.getId())
                .details(details(shift)));
        return toResponse(shift);
    }

    @Transactional
    public ShiftResponse update(UUID id, ShiftRequest request) {
        Shift shift = shifts.findById(id).orElseThrow(() -> new NotFoundException("Shift"));
        ConflictException.requireVersion(request.version(), shift.getVersion());
        ShiftTimes times = times(request);
        String code = request.code().trim().toUpperCase();
        boolean rulesChange = !times.sameRulesAs(shift.times()) || !code.equals(shift.getCode());
        if (rulesChange && shifts.isAssigned(id)) {
            throw new BusinessRuleException("SHIFT_IN_USE", "This shift is assigned to employees, so its code, times "
                    + "and grace period cannot change; past time records depend on them. Create a new shift and "
                    + "assign it from the date the change starts.");
        }
        if (!code.equals(shift.getCode()) && shifts.existsByCode(code)) {
            throw new ConflictException("DUPLICATE_SHIFT", "A shift with code " + code + " already exists.");
        }
        shift.changeCode(code);
        shift.applyTimes(times);
        shift.rename(request.name(), request.active());
        shifts.flush();
        audit.record(AuditEvent.of("SHIFT_UPDATED", AuditOutcome.SUCCESS)
                .entity("SHIFT", shift.getId())
                .details(details(shift)));
        return toResponse(shift);
    }

    static ShiftTimes times(ShiftRequest request) {
        try {
            return new ShiftTimes(request.startTime(), request.endTime(), request.breakStart(),
                    request.breakMinutes(), request.graceMinutes());
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("INVALID_SHIFT", e.getMessage());
        }
    }

    private static Map<String, Object> details(Shift shift) {
        ShiftTimes t = shift.times();
        return Map.of("code", shift.getCode(), "start", t.start().toString(), "end", t.end().toString(),
                "breakMinutes", t.breakMinutes(), "graceMinutes", t.graceMinutes(), "active", shift.isActive());
    }

    static ShiftResponse toResponse(Shift shift) {
        ShiftTimes t = shift.times();
        return new ShiftResponse(shift.getId(), shift.getCode(), shift.getName(), t.start(), t.end(), t.breakStart(),
                t.breakMinutes(), t.graceMinutes(), t.scheduledMinutes(), t.overnight(), shift.isActive(),
                shift.getVersion());
    }
}
