package com.company.hris.desktop.views.payroll;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.company.hris.contracts.payroll.ContributionBracket;
import com.company.hris.contracts.payroll.TaxBracket;

/**
 * Reads contribution and tax brackets from CSV text: a header row, then one bracket per row. Blank cells
 * mean "no limit" for upper bounds and bases, and zero for amounts and rates. Rates are fractions
 * (0.05) or percentages (5%).
 */
final class BracketCsv {

    static final String CONTRIBUTION_HEADER = "lower_bound,upper_bound,employee_fixed,employer_fixed,ec_fixed,"
            + "employee_rate,employer_rate,base_floor,base_ceiling";
    static final String TAX_HEADER = "lower_bound,upper_bound,base_tax,rate,excess_over";

    private BracketCsv() {
    }

    static List<ContributionBracket> contribution(String text) {
        List<ContributionBracket> brackets = new ArrayList<>();
        for (Row row : rows(text, CONTRIBUTION_HEADER)) {
            brackets.add(new ContributionBracket(row.amount(0, true), row.optional(1), row.amount(2, false),
                    row.amount(3, false), row.amount(4, false), row.rate(5), row.rate(6), row.optional(7),
                    row.optional(8)));
        }
        return brackets;
    }

    static List<TaxBracket> tax(String text) {
        List<TaxBracket> brackets = new ArrayList<>();
        for (Row row : rows(text, TAX_HEADER)) {
            brackets.add(new TaxBracket(row.amount(0, true), row.optional(1), row.amount(2, false), row.rate(3),
                    row.amount(4, false)));
        }
        return brackets;
    }

    private record Row(int line, String[] cells) {

        String cell(int i) {
            return i < cells.length ? cells[i].trim() : "";
        }

        BigDecimal amount(int i, boolean required) {
            String value = cell(i);
            if (value.isEmpty()) {
                if (required) {
                    throw new IllegalArgumentException("Line " + line + ": column " + (i + 1) + " is empty.");
                }
                return BigDecimal.ZERO;
            }
            return parse(value, i);
        }

        BigDecimal optional(int i) {
            String value = cell(i);
            return value.isEmpty() ? null : parse(value, i);
        }

        BigDecimal rate(int i) {
            String value = cell(i);
            if (value.isEmpty()) {
                return BigDecimal.ZERO;
            }
            if (value.endsWith("%")) {
                return parse(value.substring(0, value.length() - 1).trim(), i).movePointLeft(2);
            }
            return parse(value, i);
        }

        private BigDecimal parse(String value, int i) {
            try {
                BigDecimal number = new BigDecimal(value.replace("\"", ""));
                if (number.signum() < 0) {
                    throw new IllegalArgumentException("Line " + line + ": column " + (i + 1)
                            + " cannot be negative.");
                }
                return number;
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Line " + line + ": \"" + value + "\" in column " + (i + 1)
                        + " is not a number. Write numbers without commas, e.g. 10417.00.");
            }
        }
    }

    private static List<Row> rows(String text, String header) {
        String[] lines = text.replace("\uFEFF", "").split("\\R");
        List<Row> rows = new ArrayList<>();
        boolean headerSeen = false;
        int expected = header.split(",").length;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (!headerSeen) {
                if (!line.replace(" ", "").toLowerCase(Locale.ROOT).equals(header)) {
                    throw new IllegalArgumentException("The first row must be the header: " + header);
                }
                headerSeen = true;
                continue;
            }
            String[] cells = line.split(",", -1);
            if (cells.length != expected) {
                throw new IllegalArgumentException("Line " + (i + 1) + " has " + cells.length + " columns; "
                        + expected + " are expected.");
            }
            rows.add(new Row(i + 1, cells));
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("The file has no brackets.");
        }
        return rows;
    }
}
