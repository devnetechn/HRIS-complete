package com.company.hris.contracts.attendance;

import java.math.BigDecimal;

public record DtrTotals(int daysPresent, int daysAbsent, int daysIncomplete, int restDaysWorked, int holidaysWorked,
                        int regularMinutes, int lateMinutes, int undertimeMinutes, int overtimeMinutes,
                        int nightRegularMinutes, int nightOvertimeMinutes, BigDecimal paidLeaveDays,
                        BigDecimal unpaidLeaveDays) {
}
