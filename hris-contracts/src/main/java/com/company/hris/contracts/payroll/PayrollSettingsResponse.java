package com.company.hris.contracts.payroll;

import java.math.BigDecimal;
import java.time.Instant;

/** {@code workDaysPerYear} is null until payroll settings are first saved; payroll cannot run before. */
public record PayrollSettingsResponse(Integer workDaysPerYear, BigDecimal hoursPerDay, BigDecimal restDayRate,
                                      BigDecimal specialHolidayRate, BigDecimal specialHolidayRestRate,
                                      BigDecimal regularHolidayRate, BigDecimal regularHolidayRestRate,
                                      BigDecimal overtimeRate, BigDecimal overtimePremiumRate,
                                      BigDecimal nightDifferentialRate, boolean requireSeparateApprover,
                                      String updatedBy, Instant updatedAt, long version) {
}
