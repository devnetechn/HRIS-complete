package com.company.hris.attendance.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.attendance.domain.OvertimeApproval;
import com.company.hris.attendance.infrastructure.OvertimeApprovalRepository;
import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.payroll.OvertimeApprovalRequest;
import com.company.hris.contracts.payroll.OvertimeApprovalResponse;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

/**
 * Overtime approval. The time record shows the time worked after the shift; payroll pays only what is
 * approved here, up to that time. Approving again replaces the approval; both and revoking are audited.
 */
@Service
public class OvertimeService {

    private final OvertimeApprovalRepository approvals;
    private final DtrService dtr;
    private final UserDirectory userDirectory;
    private final AuditService audit;
    private final Clock clock;
    private final TimeLock timeLock;

    public OvertimeService(OvertimeApprovalRepository approvals, DtrService dtr, UserDirectory userDirectory,
                           AuditService audit, Clock clock, TimeLock timeLock) {
        this.approvals = approvals;
        this.dtr = dtr;
        this.userDirectory = userDirectory;
        this.audit = audit;
        this.clock = clock;
        this.timeLock = timeLock;
    }

    @Transactional(readOnly = true)
    public List<OvertimeApprovalResponse> list(UUID employeeId, LocalDate from, LocalDate to) {
        DateRanges.require(from, to);
        List<OvertimeApproval> found = approvals.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(employeeId,
                from, to);
        Map<UUID, String> usernames = userDirectory.usernames(found.stream().map(OvertimeApproval::getApprovedBy)
                .toList());
        return found.stream().map(a -> toResponse(a, usernames)).toList();
    }

    @Transactional
    public OvertimeApprovalResponse approve(UUID employeeId, OvertimeApprovalRequest request) {
        timeLock.requireOpen(employeeId, request.workDate());
        DtrDayResponse day = dtr.dtr(employeeId, request.workDate(), request.workDate()).days().getFirst();
        if (day.overtimeMinutes() == 0) {
            throw new BusinessRuleException("NO_OVERTIME", "The time record shows no overtime on "
                    + request.workDate() + ".");
        }
        if (request.approvedMinutes() > day.overtimeMinutes()) {
            throw new BusinessRuleException("OVERTIME_EXCEEDS_RECORD", "Only " + day.overtimeMinutes()
                    + " minutes of overtime were recorded on " + request.workDate() + ".");
        }
        OvertimeApproval approval = approvals.findByEmployeeIdAndWorkDate(employeeId, request.workDate())
                .orElseGet(() -> new OvertimeApproval(employeeId, request.workDate()));
        approval.approve(request.approvedMinutes(), request.reason().trim(), CurrentUser.idOrNull(), clock.instant());
        approval = approvals.saveAndFlush(approval);
        audit.record(AuditEvent.of("OVERTIME_APPROVED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employeeId)
                .details(Map.of("workDate", request.workDate().toString(), "minutes", request.approvedMinutes(),
                        "recordedMinutes", day.overtimeMinutes(), "reason", approval.getReason())));
        return toResponse(approval, userDirectory.usernames(java.util.Collections.singletonList(approval.getApprovedBy())));
    }

    @Transactional
    public void revoke(UUID employeeId, LocalDate workDate) {
        timeLock.requireOpen(employeeId, workDate);
        OvertimeApproval approval = approvals.findByEmployeeIdAndWorkDate(employeeId, workDate)
                .orElseThrow(() -> new NotFoundException("Overtime approval"));
        audit.record(AuditEvent.of("OVERTIME_APPROVAL_REVOKED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employeeId)
                .details(Map.of("workDate", workDate.toString(), "minutes", approval.getApprovedMinutes())));
        approvals.delete(approval);
    }

    private static OvertimeApprovalResponse toResponse(OvertimeApproval a, Map<UUID, String> usernames) {
        return new OvertimeApprovalResponse(a.getId(), a.getEmployeeId(), a.getWorkDate(), a.getApprovedMinutes(),
                a.getReason(), a.getApprovedBy() == null ? null : usernames.get(a.getApprovedBy()),
                a.getApprovedAt());
    }
}
