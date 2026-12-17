package com.company.hris.contracts.leave;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * One leave type's balance for a year. {@code credited} is credits plus adjustments, {@code used} is
 * approved leave less restored days, {@code pending} is leave filed but not yet decided, and
 * {@code available} is credited - used - pending.
 */
public record LeaveBalanceResponse(UUID leaveTypeId, String leaveTypeCode, String leaveTypeName, int year,
                                   BigDecimal credited, BigDecimal used, BigDecimal pending, BigDecimal available) {
}
