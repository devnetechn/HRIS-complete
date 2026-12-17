package com.company.hris.payroll.domain;

import java.math.BigDecimal;
import java.util.List;

import com.company.hris.contracts.payroll.TaxBracket;

/** A withholding tax table for one pay frequency. */
public record TaxSchedule(List<TaxBracket> brackets) {

    public TaxSchedule {
        BracketRules.requireContiguous(brackets.stream().map(TaxBracket::lowerBound).toList(),
                brackets.stream().map(TaxBracket::upperBound).toList());
        brackets = List.copyOf(brackets);
    }

    public BigDecimal tax(BigDecimal taxable) {
        if (taxable.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        TaxBracket b = brackets.get(BracketRules.indexOf(taxable,
                brackets.stream().map(TaxBracket::lowerBound).toList()));
        BigDecimal excess = taxable.subtract(b.excessOver()).max(BigDecimal.ZERO);
        return Money.round(b.baseTax().add(excess.multiply(b.rate())));
    }
}
