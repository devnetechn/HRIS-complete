package com.company.hris.contracts.leave;

import java.util.UUID;

public record LeaveTypeResponse(UUID id, String code, String name, boolean paid, boolean tracksBalance,
                                LeaveCountBasis countBasis, boolean allowHalfDay, boolean active, boolean inUse,
                                long version) {
}
