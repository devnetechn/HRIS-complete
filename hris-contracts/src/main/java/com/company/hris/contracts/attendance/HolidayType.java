package com.company.hris.contracts.attendance;

/**
 * Kinds of Philippine holidays. The dates change every year by proclamation, so HR enters them;
 * none are seeded. Pay premiums for each type are applied by payroll.
 */
public enum HolidayType {
    REGULAR, SPECIAL_NON_WORKING, SPECIAL_WORKING
}
