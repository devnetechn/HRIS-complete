package com.company.hris.reports.application;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import com.company.hris.common.error.BusinessRuleException;

final class ReportRanges {

    private ReportRanges() {
    }

    static void require(LocalDate from, LocalDate to, int maxDays) {
        if (from == null || to == null) {
            throw new BusinessRuleException("INVALID_RANGE", "Choose the first and last date.");
        }
        if (to.isBefore(from)) {
            throw new BusinessRuleException("INVALID_RANGE", "The last date is before the first date.");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > maxDays) {
            throw new BusinessRuleException("RANGE_TOO_LONG", "Choose at most " + maxDays + " days.");
        }
    }
}
