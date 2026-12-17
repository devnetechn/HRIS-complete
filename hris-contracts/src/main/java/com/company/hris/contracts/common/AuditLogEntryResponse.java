package com.company.hris.contracts.common;

import java.time.Instant;
import java.util.UUID;

public record AuditLogEntryResponse(
        UUID id,
        Instant occurredAt,
        String actorUsername,
        String action,
        String entityType,
        String entityId,
        String outcome,
        String detailsJson,
        String ipAddress) {
}
