package com.company.hris.contracts.payroll;

/** EARNING lines may be negative (absences, tardiness). EMPLOYER lines are not deducted from pay. */
public enum PayLineCategory {
    EARNING, CONTRIBUTION, TAX, DEDUCTION, EMPLOYER
}
