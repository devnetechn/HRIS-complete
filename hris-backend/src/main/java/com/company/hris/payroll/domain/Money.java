package com.company.hris.payroll.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** The single rounding rule of payroll: each line amount is rounded half-up to centavos. */
public final class Money {

    /** Precision for intermediate rates (daily, hourly, per-minute). */
    static final MathContext RATE = new MathContext(20, RoundingMode.HALF_UP);

    private Money() {
    }

    public static BigDecimal round(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    static BigDecimal divide(BigDecimal a, BigDecimal b) {
        return a.divide(b, RATE);
    }
}
