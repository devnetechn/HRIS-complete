package com.company.hris.contracts.employee;

/** Formatted IDs; when {@code masked} is true only the last four digits are shown. */
public record GovernmentIdsResponse(String tin, String sss, String philhealth, String pagibig, boolean masked) {
}
