package com.company.hris.contracts.employee;

/**
 * Each field: {@code null} keeps the stored value, an empty string clears it, anything else
 * replaces it. Separators (dashes, spaces) are accepted and stripped by the server.
 */
public record GovernmentIdsRequest(String tin, String sss, String philhealth, String pagibig) {

    public static GovernmentIdsRequest none() {
        return new GovernmentIdsRequest(null, null, null, null);
    }

    @Override
    public String toString() {
        return "GovernmentIdsRequest[****]";
    }
}
