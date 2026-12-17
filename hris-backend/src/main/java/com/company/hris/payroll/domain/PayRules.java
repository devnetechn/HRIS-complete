package com.company.hris.payroll.domain;

import java.math.BigDecimal;

/** The payroll settings a computation uses. Multipliers apply to the hourly rate. */
public record PayRules(int workDaysPerYear, BigDecimal hoursPerDay, BigDecimal restDayRate,
                       BigDecimal specialHolidayRate, BigDecimal specialHolidayRestRate,
                       BigDecimal regularHolidayRate, BigDecimal regularHolidayRestRate, BigDecimal overtimeRate,
                       BigDecimal overtimePremiumRate, BigDecimal nightDifferentialRate) {
}
