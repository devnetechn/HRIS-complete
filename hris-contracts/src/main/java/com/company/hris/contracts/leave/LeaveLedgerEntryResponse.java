package com.company.hris.contracts.leave;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record LeaveLedgerEntryResponse(UUID id, String leaveTypeCode, int year, LeaveEntryType entryType,
                                       BigDecimal days, UUID leaveRequestId, String reason, String recordedBy,
                                       Instant recordedAt) {
}
