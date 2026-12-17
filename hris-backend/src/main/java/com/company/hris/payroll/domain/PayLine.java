package com.company.hris.payroll.domain;

import java.math.BigDecimal;
import java.util.UUID;

import com.company.hris.contracts.payroll.PayLineCategory;

/** One computed line of a payslip. {@code unit} is DAYS or HOURS when {@code quantity} is set. */
public record PayLine(PayLineCategory category, String code, String label, BigDecimal quantity, String unit,
                      BigDecimal amount, boolean taxable, UUID loanId) {

    static PayLine of(PayLineCategory category, String code, String label, BigDecimal amount, boolean taxable) {
        return new PayLine(category, code, label, null, null, amount, taxable, null);
    }
}
