package com.company.hris.contracts.payroll;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.company.hris.contracts.employee.RateType;

/** One employee's pay in a run. {@code lines} is empty in list responses. */
public record PayrollDetailResponse(UUID id, UUID runId, UUID employeeId, String employeeNumber, String employeeName,
                                    String departmentName, String positionTitle, RateType rateType,
                                    BigDecimal rateAmount, BigDecimal dailyRate, BigDecimal monthlyBasis,
                                    BigDecimal daysWorked, BigDecimal daysAbsent, int lateUndertimeMinutes,
                                    int overtimeMinutes, BigDecimal paidLeaveDays, BigDecimal unpaidLeaveDays,
                                    BigDecimal grossPay, BigDecimal taxableIncome, BigDecimal employeeContributions,
                                    BigDecimal employerContributions, BigDecimal withholdingTax,
                                    BigDecimal otherDeductions, BigDecimal netPay, List<String> warnings,
                                    List<PayLineResponse> lines) {
}
