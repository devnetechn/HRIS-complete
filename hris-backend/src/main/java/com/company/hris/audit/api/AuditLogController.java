package com.company.hris.audit.api;

import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditLogEntry;
import com.company.hris.contracts.common.AuditLogEntryResponse;
import com.company.hris.contracts.common.PageResponse;

@RestController
@RequestMapping("/api/v1/audit-logs")
public class AuditLogController {

    private final AuditService auditService;

    public AuditLogController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public PageResponse<AuditLogEntryResponse> search(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        Page<AuditLogEntry> result = auditService.search(action, actor, page, size);
        return new PageResponse<>(
                result.map(AuditLogController::toResponse).getContent(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    private static AuditLogEntryResponse toResponse(AuditLogEntry entry) {
        return new AuditLogEntryResponse(entry.getId(), entry.getOccurredAt(), entry.getActorUsername(),
                entry.getAction(), entry.getEntityType(), entry.getEntityId(), entry.getOutcome().name(),
                entry.getDetails(), entry.getIpAddress());
    }
}
