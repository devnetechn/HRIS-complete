package com.company.hris.contracts.attendance;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record DtrResponse(UUID employeeId, String employeeNumber, String employeeName, LocalDate from, LocalDate to,
                          List<DtrDayResponse> days, DtrTotals totals) {
}
