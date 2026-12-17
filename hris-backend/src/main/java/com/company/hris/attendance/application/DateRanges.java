package com.company.hris.attendance.application;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import com.company.hris.common.error.BusinessRuleException;

final class DateRanges {

    static final int MAX_DAYS = 62;

    private DateRanges() {
    }

    static void require(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new BusinessRuleException("INVALID_RANGE", "Give both a start and an end date.");
        }
        if (to.isBefore(from)) {
            throw new BusinessRuleException("INVALID_RANGE", "The end date is before the start date.");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
            throw new BusinessRuleException("INVALID_RANGE", "Choose a range of " + MAX_DAYS + " days or fewer.");
        }
    }
}
