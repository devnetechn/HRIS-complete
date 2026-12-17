package com.company.hris.employee.domain;

import java.util.Set;

import com.company.hris.common.error.BusinessRuleException;

/**
 * Philippine government identifiers. Values are stored as digits only and formatted for display.
 * Only length is validated: none of these numbers has a publicly documented check digit.
 */
public enum GovernmentIdType {

    /** BIR TIN: 9 digits plus an optional 3- or 5-digit branch code. */
    TIN("TIN", Set.of(9, 12, 14)),
    /** SSS number: 10 digits, shown as 12-3456789-0. */
    SSS("SSS number", Set.of(10)),
    /** PhilHealth Identification Number: 12 digits, shown as 12-345678901-2. */
    PHILHEALTH("PhilHealth number", Set.of(12)),
    /** Pag-IBIG MID number: 12 digits, shown as 1234-5678-9012. */
    PAGIBIG("Pag-IBIG MID number", Set.of(12));

    private final String label;
    private final Set<Integer> allowedLengths;

    GovernmentIdType(String label, Set<Integer> allowedLengths) {
        this.label = label;
        this.allowedLengths = allowedLengths;
    }

    public String label() {
        return label;
    }

    /**
     * Strips separators and validates.
     *
     * @return the digits, or {@code null} when the input is blank
     */
    public String normalize(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String trimmed = input.trim();
        if (!trimmed.matches("[0-9\\- ]+")) {
            throw new BusinessRuleException("INVALID_GOVERNMENT_ID", label + " may contain only digits and dashes.");
        }
        String digits = trimmed.replaceAll("[^0-9]", "");
        if (!allowedLengths.contains(digits.length())) {
            throw new BusinessRuleException("INVALID_GOVERNMENT_ID",
                    label + " must have " + describeLengths() + " digits.");
        }
        if (digits.chars().distinct().count() == 1) {
            throw new BusinessRuleException("INVALID_GOVERNMENT_ID", label + " is not a valid number.");
        }
        return digits;
    }

    public String format(String digits) {
        if (digits == null) {
            return null;
        }
        return switch (this) {
            case TIN -> digits.substring(0, 3) + "-" + digits.substring(3, 6) + "-" + digits.substring(6, 9)
                    + (digits.length() > 9 ? "-" + digits.substring(9) : "");
            case SSS -> digits.substring(0, 2) + "-" + digits.substring(2, 9) + "-" + digits.substring(9);
            case PHILHEALTH -> digits.substring(0, 2) + "-" + digits.substring(2, 11) + "-" + digits.substring(11);
            case PAGIBIG -> digits.substring(0, 4) + "-" + digits.substring(4, 8) + "-" + digits.substring(8);
        };
    }

    /** Formatted value with every digit except the last four replaced by a bullet. */
    public String mask(String digits) {
        if (digits == null) {
            return null;
        }
        String formatted = format(digits);
        StringBuilder masked = new StringBuilder(formatted.length());
        int digitsSeen = 0;
        for (char c : formatted.toCharArray()) {
            if (Character.isDigit(c)) {
                digitsSeen++;
                masked.append(digitsSeen > digits.length() - 4 ? c : '•');
            } else {
                masked.append(c);
            }
        }
        return masked.toString();
    }

    private String describeLengths() {
        return switch (this) {
            case TIN -> "9, 12 or 14";
            default -> String.valueOf(allowedLengths.iterator().next());
        };
    }
}
