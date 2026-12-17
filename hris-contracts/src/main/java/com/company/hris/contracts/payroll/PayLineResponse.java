package com.company.hris.contracts.payroll;

import java.math.BigDecimal;
import java.util.UUID;

/** {@code unit} is DAYS or HOURS when {@code quantity} is set. */
public record PayLineResponse(PayLineCategory category, String code, String label, BigDecimal quantity, String unit,
                              BigDecimal amount, boolean taxable, UUID loanId) {
}
