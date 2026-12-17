package com.company.hris.contracts.leave;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The days a leave would take, before it is filed.
 *
 * @param available the balance left after pending leaves, or null when the type has no balance
 */
public record LeavePreviewResponse(BigDecimal days, List<LocalDate> dates, BigDecimal available) {
}
