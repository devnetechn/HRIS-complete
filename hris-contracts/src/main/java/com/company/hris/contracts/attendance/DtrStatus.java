package com.company.hris.contracts.attendance;

public enum DtrStatus {
    /** Worked a scheduled work day (late or undertime minutes may still apply). */
    PRESENT,
    /** Scheduled work day with no punches after the day has ended. */
    ABSENT,
    /** Only one punch (time-in or time-out missing) after the day has ended. */
    INCOMPLETE,
    REST_DAY,
    REST_DAY_WORKED,
    /** Regular or special non-working holiday without work. */
    HOLIDAY,
    HOLIDAY_WORKED,
    /** A full-day approved leave on a work day without punches. */
    ON_LEAVE,
    /** The employee has no schedule assignment for this date. */
    NO_SCHEDULE,
    /** Before the hire date or after the separation date. */
    NOT_EMPLOYED,
    /** The day has not ended yet. */
    PENDING
}
