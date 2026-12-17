package com.company.hris.contracts.leave;

/** How the days of a leave are counted. */
public enum LeaveCountBasis {
    /** Only scheduled work days count; rest days and non-working holidays inside the range are skipped. */
    WORK_DAYS,
    /** Every calendar day in the range counts (for example maternity leave). */
    CALENDAR_DAYS
}
