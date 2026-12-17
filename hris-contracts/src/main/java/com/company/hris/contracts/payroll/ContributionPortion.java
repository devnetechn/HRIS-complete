package com.company.hris.contracts.payroll;

/** How much of the month's SSS, PhilHealth and Pag-IBIG contributions a payroll deducts. */
public enum ContributionPortion {
    /** Nothing this payroll. */
    NONE,
    /** Half of the monthly contribution (first cutoff of a semi-monthly payroll). */
    HALF,
    /** The month's contribution less what finalized payrolls of the same month already deducted. */
    REMAINDER
}
