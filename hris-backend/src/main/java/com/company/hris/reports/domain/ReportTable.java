package com.company.hris.reports.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A report as typed values: the exporters format them (Excel keeps numbers as numbers). Columns of
 * kind MONEY, NUMBER, INTEGER and MINUTES can be totalled.
 */
public final class ReportTable {

    public enum Kind { TEXT, DATE, DATETIME, MONEY, NUMBER, INTEGER, MINUTES }

    public record Column(String header, Kind kind, int width, boolean total) {

        public boolean numeric() {
            return kind == Kind.MONEY || kind == Kind.NUMBER || kind == Kind.INTEGER || kind == Kind.MINUTES;
        }
    }

    private final String code;
    private final String title;
    private final List<String> subtitle = new ArrayList<>();
    private final List<Column> columns = new ArrayList<>();
    private final List<List<Object>> rows = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private boolean landscape;

    public ReportTable(String code, String title) {
        this.code = Objects.requireNonNull(code);
        this.title = Objects.requireNonNull(title);
    }

    public ReportTable subtitle(String line) {
        subtitle.add(line);
        return this;
    }

    public ReportTable note(String line) {
        notes.add(line);
        return this;
    }

    public ReportTable landscape() {
        landscape = true;
        return this;
    }

    /** A column; {@code width} is relative (characters, roughly). Numeric columns are totalled. */
    public ReportTable column(String header, Kind kind, int width) {
        columns.add(new Column(header, kind, width, kind == Kind.MONEY || kind == Kind.MINUTES
                || kind == Kind.INTEGER || kind == Kind.NUMBER));
        return this;
    }

    /** A numeric column that is not totalled, such as a rate. */
    public ReportTable columnNoTotal(String header, Kind kind, int width) {
        columns.add(new Column(header, kind, width, false));
        return this;
    }

    public ReportTable row(Object... values) {
        if (values.length != columns.size()) {
            throw new IllegalArgumentException(code + ": row has " + values.length + " values for "
                    + columns.size() + " columns");
        }
        rows.add(Arrays.asList(values));
        return this;
    }

    public boolean hasTotals() {
        return !rows.isEmpty() && columns.stream().anyMatch(Column::total);
    }

    /** One value per column: the sum for totalled columns, null elsewhere. */
    public List<Object> totals() {
        List<Object> totals = new ArrayList<>();
        for (int c = 0; c < columns.size(); c++) {
            Column column = columns.get(c);
            if (!column.total()) {
                totals.add(null);
                continue;
            }
            if (column.kind() == Kind.MINUTES || column.kind() == Kind.INTEGER) {
                long sum = 0;
                for (List<Object> row : rows) {
                    sum += row.get(c) == null ? 0 : ((Number) row.get(c)).longValue();
                }
                totals.add(sum);
            } else {
                BigDecimal sum = BigDecimal.ZERO;
                for (List<Object> row : rows) {
                    if (row.get(c) != null) {
                        sum = sum.add((BigDecimal) row.get(c));
                    }
                }
                totals.add(sum);
            }
        }
        return totals;
    }

    public String code() {
        return code;
    }

    public String title() {
        return title;
    }

    public List<String> subtitle() {
        return subtitle;
    }

    public List<Column> columns() {
        return columns;
    }

    public List<List<Object>> rows() {
        return rows;
    }

    public List<String> notes() {
        return notes;
    }

    public boolean isLandscape() {
        return landscape;
    }
}
