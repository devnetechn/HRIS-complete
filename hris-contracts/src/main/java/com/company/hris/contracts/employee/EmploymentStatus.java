package com.company.hris.contracts.employee;

public enum EmploymentStatus {
    ACTIVE, SUSPENDED, RESIGNED, TERMINATED, END_OF_CONTRACT, RETIRED, DECEASED, INACTIVE;

    /** Statuses that end employment; payroll and attendance stop at the separation date. */
    public boolean isSeparated() {
        return this == RESIGNED || this == TERMINATED || this == END_OF_CONTRACT || this == RETIRED || this == DECEASED;
    }
}
