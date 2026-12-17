package com.company.hris.audit.application;

import java.util.Map;
import java.util.UUID;

import com.company.hris.audit.domain.AuditOutcome;

/**
 * One auditable occurrence. {@code details} must never contain secrets (passwords, tokens)
 * or more personal data than the reviewer needs.
 */
public record AuditEvent(
        String action,
        AuditOutcome outcome,
        UUID actorUserId,
        String actorUsername,
        String entityType,
        String entityId,
        Map<String, ?> details,
        String ipAddress) {

    public static AuditEvent of(String action, AuditOutcome outcome) {
        return new AuditEvent(action, outcome, null, null, null, null, Map.of(), null);
    }

    public AuditEvent actor(UUID userId, String username) {
        return new AuditEvent(action, outcome, userId, username, entityType, entityId, details, ipAddress);
    }

    public AuditEvent entity(String type, Object id) {
        return new AuditEvent(action, outcome, actorUserId, actorUsername, type,
                id == null ? null : id.toString(), details, ipAddress);
    }

    public AuditEvent details(Map<String, ?> values) {
        return new AuditEvent(action, outcome, actorUserId, actorUsername, entityType, entityId, values, ipAddress);
    }

    public AuditEvent ip(String address) {
        return new AuditEvent(action, outcome, actorUserId, actorUsername, entityType, entityId, details, address);
    }
}
