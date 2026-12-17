package com.company.hris.contracts.leave;

/** Kinds of leave ledger entries. A balance is the sum of its entries. */
public enum LeaveEntryType {
    /** The yearly credit, given once per employee, leave type and year. */
    CREDIT,
    /** A manual correction by HR, positive or negative, with a reason. */
    ADJUSTMENT,
    /** Days taken by an approved leave (negative). */
    USED,
    /** Days given back when an approved leave is cancelled (positive). */
    RESTORED
}
