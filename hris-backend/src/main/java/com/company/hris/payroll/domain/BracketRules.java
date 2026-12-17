package com.company.hris.payroll.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * Brackets must cover every amount from zero up, without gaps or overlaps: the first starts at 0,
 * each next one starts one centavo above the previous upper bound, and only the last is open-ended.
 */
public final class BracketRules {

    private static final BigDecimal CENTAVO = new BigDecimal("0.01");

    private BracketRules() {
    }

    public static void requireContiguous(List<BigDecimal> lowers, List<BigDecimal> uppers) {
        if (lowers.isEmpty()) {
            throw new IllegalArgumentException("A table needs at least one bracket.");
        }
        if (lowers.getFirst().signum() != 0) {
            throw new IllegalArgumentException("The first bracket must start at 0.");
        }
        for (int i = 0; i < lowers.size(); i++) {
            BigDecimal upper = uppers.get(i);
            boolean last = i == lowers.size() - 1;
            if (last != (upper == null)) {
                throw new IllegalArgumentException(last ? "The last bracket must have no upper limit."
                        : "Bracket " + (i + 1) + " needs an upper limit.");
            }
            if (upper != null && upper.compareTo(lowers.get(i)) < 0) {
                throw new IllegalArgumentException("Bracket " + (i + 1) + " ends before it starts.");
            }
            if (i > 0 && lowers.get(i).compareTo(uppers.get(i - 1).add(CENTAVO)) != 0) {
                throw new IllegalArgumentException("Bracket " + (i + 1) + " must start at "
                        + uppers.get(i - 1).add(CENTAVO).toPlainString() + ", one centavo after bracket " + i + ".");
            }
        }
    }

    /** The bracket for an amount; amounts below zero use the first bracket. */
    static int indexOf(BigDecimal amount, List<BigDecimal> lowers) {
        int index = 0;
        for (int i = 0; i < lowers.size(); i++) {
            if (amount.compareTo(lowers.get(i)) >= 0) {
                index = i;
            }
        }
        return index;
    }
}
