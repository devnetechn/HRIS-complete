package com.company.hris.leave.application;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.ConflictException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.leave.LeaveTypeRequest;
import com.company.hris.contracts.leave.LeaveTypeResponse;
import com.company.hris.leave.domain.LeaveType;
import com.company.hris.leave.infrastructure.LeaveTypeRepository;

/**
 * Leave types. Nothing is seeded: the company sets up its own types, statutory ones included. Once a
 * type has leave filed or credits given, its code, paid flag, balance tracking and day counting are
 * fixed, because past leave and balances depend on them; only the name, half-day option and active
 * flag may change.
 */
@Service
public class LeaveTypeService {

    private final LeaveTypeRepository types;
    private final AuditService audit;

    public LeaveTypeService(LeaveTypeRepository types, AuditService audit) {
        this.types = types;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<LeaveTypeResponse> list() {
        Set<UUID> used = new HashSet<>(types.findIdsWithRequests());
        used.addAll(types.findIdsWithLedgerEntries());
        return types.findAllByOrderByCodeAsc().stream().map(t -> toResponse(t, used.contains(t.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public LeaveType require(UUID id) {
        return types.findById(id).orElseThrow(() -> new NotFoundException("Leave type"));
    }

    @Transactional
    public LeaveTypeResponse create(LeaveTypeRequest request) {
        String code = LeaveType.normalizeCode(request.code());
        if (types.existsByCode(code)) {
            throw new ConflictException("DUPLICATE_LEAVE_TYPE", "A leave type with code " + code + " already exists.");
        }
        LeaveType type = types.saveAndFlush(new LeaveType(code, request.name(), request.paid(), request.tracksBalance(),
                request.countBasis(), request.allowHalfDay(), request.active()));
        record("LEAVE_TYPE_CREATED", type);
        return toResponse(type, false);
    }

    @Transactional
    public LeaveTypeResponse update(UUID id, LeaveTypeRequest request) {
        LeaveType type = require(id);
        ConflictException.requireVersion(request.version(), type.getVersion());
        String code = LeaveType.normalizeCode(request.code());
        boolean used = types.hasRequests(id) || types.hasLedgerEntries(id);
        if (!type.sameRules(code, request.paid(), request.tracksBalance(), request.countBasis())) {
            if (used) {
                throw new BusinessRuleException("LEAVE_TYPE_IN_USE", "Leave has been filed or credited under this "
                        + "type, so its code, pay, balance and day counting cannot change. Create a new type and "
                        + "make this one inactive.");
            }
            if (!code.equals(type.getCode()) && types.existsByCode(code)) {
                throw new ConflictException("DUPLICATE_LEAVE_TYPE", "A leave type with code " + code
                        + " already exists.");
            }
            type.changeRules(code, request.paid(), request.tracksBalance(), request.countBasis());
        }
        type.update(request.name(), request.allowHalfDay(), request.active());
        types.flush();
        record("LEAVE_TYPE_UPDATED", type);
        return toResponse(type, used);
    }

    private void record(String action, LeaveType type) {
        audit.record(AuditEvent.of(action, AuditOutcome.SUCCESS)
                .entity("LEAVE_TYPE", type.getId())
                .details(Map.of("code", type.getCode(), "name", type.getName(), "paid", type.isPaid(),
                        "tracksBalance", type.isTracksBalance(), "countBasis", type.getCountBasis().name(),
                        "allowHalfDay", type.isAllowHalfDay(), "active", type.isActive())));
    }

    static LeaveTypeResponse toResponse(LeaveType t, boolean inUse) {
        return new LeaveTypeResponse(t.getId(), t.getCode(), t.getName(), t.isPaid(), t.isTracksBalance(),
                t.getCountBasis(), t.isAllowHalfDay(), t.isActive(), inUse, t.getVersion());
    }
}
