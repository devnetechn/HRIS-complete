package com.company.hris.payroll.domain;

import java.math.BigDecimal;
import java.util.List;

public record PayResult(BigDecimal dailyRate, BigDecimal monthlyBasis, BigDecimal daysWorked, BigDecimal daysAbsent,
                        int lateUndertimeMinutes, int overtimeMinutes, BigDecimal paidLeaveDays,
                        BigDecimal unpaidLeaveDays, List<PayLine> lines, BigDecimal grossPay,
                        BigDecimal taxableIncome, BigDecimal employeeContributions,
                        BigDecimal employerContributions, BigDecimal withholdingTax, BigDecimal otherDeductions,
                        BigDecimal netPay, List<String> warnings) {
}
