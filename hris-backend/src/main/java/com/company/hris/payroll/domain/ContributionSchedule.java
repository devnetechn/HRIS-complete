package com.company.hris.payroll.domain;

import java.math.BigDecimal;
import java.util.List;

import com.company.hris.contracts.payroll.ContributionBracket;

/** A contribution table: the monthly employee, employer and EC amounts for a monthly compensation. */
public record ContributionSchedule(List<ContributionBracket> brackets) {

    public record Monthly(BigDecimal employee, BigDecimal employer, BigDecimal ec) {

        public static final Monthly ZERO = new Monthly(BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2),
                BigDecimal.ZERO.setScale(2));
    }

    public ContributionSchedule {
        BracketRules.requireContiguous(brackets.stream().map(ContributionBracket::lowerBound).toList(),
                brackets.stream().map(ContributionBracket::upperBound).toList());
        brackets = List.copyOf(brackets);
    }

    public Monthly monthly(BigDecimal compensation) {
        ContributionBracket b = brackets.get(BracketRules.indexOf(compensation,
                brackets.stream().map(ContributionBracket::lowerBound).toList()));
        BigDecimal base = compensation;
        if (b.baseFloor() != null && base.compareTo(b.baseFloor()) < 0) {
            base = b.baseFloor();
        }
        if (b.baseCeiling() != null && base.compareTo(b.baseCeiling()) > 0) {
            base = b.baseCeiling();
        }
        return new Monthly(
                Money.round(b.employeeFixed().add(base.multiply(b.employeeRate()))),
                Money.round(b.employerFixed().add(base.multiply(b.employerRate()))),
                Money.round(b.ecFixed()));
    }
}
