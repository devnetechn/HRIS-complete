package com.company.hris.contracts.attendance;

import java.time.Instant;
import java.util.UUID;

public record PunchResponse(UUID id, Instant punchTime, PunchType type, PunchSource source, String reason,
                            String recordedBy, Instant recordedAt, boolean voided, String voidReason,
                            String voidedBy, Instant voidedAt) {
}
