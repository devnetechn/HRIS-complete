package com.company.hris.reports.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.company.hris.contracts.reports.ReportColumn;
import com.company.hris.contracts.reports.ReportResponse;
import com.company.hris.reports.domain.ReportTable;

/** Display formatting shared by the JSON preview and the PDF. */
public final class ReportFormat {

    public static final ZoneId MANILA = ZoneId.of("Asia/Manila");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a", Locale.ENGLISH);

    private ReportFormat() {
    }

    public static String format(ReportTable.Kind kind, Object value) {
        if (value == null) {
            return "";
        }
        return switch (kind) {
            case TEXT -> value.toString();
            case DATE -> DATE.format((LocalDate) value);
            case DATETIME -> DATETIME.format(((Instant) value).atZone(MANILA));
            case MONEY -> money((BigDecimal) value);
            case NUMBER -> number((BigDecimal) value);
            case INTEGER -> String.valueOf(((Number) value).longValue());
            case MINUTES -> minutes(((Number) value).longValue());
        };
    }

    public static String money(BigDecimal value) {
        DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ENGLISH));
        return format.format(value.setScale(2, RoundingMode.HALF_UP));
    }

    static String number(BigDecimal value) {
        return value.stripTrailingZeros().scale() <= 0 ? value.setScale(0, RoundingMode.UNNECESSARY).toPlainString()
                : value.stripTrailingZeros().toPlainString();
    }

    static String minutes(long minutes) {
        return minutes == 0 ? "0:00" : (minutes / 60) + ":" + String.format(Locale.ENGLISH, "%02d", minutes % 60);
    }

    public static String date(LocalDate date) {
        return date == null ? "" : DATE.format(date);
    }

    public static String dateTime(Instant instant) {
        return instant == null ? "" : DATETIME.format(instant.atZone(MANILA));
    }

    /** Formatted rows: one string per cell. */
    public static List<List<String>> rows(ReportTable table) {
        List<List<String>> rows = new ArrayList<>();
        for (List<Object> row : table.rows()) {
            List<String> cells = new ArrayList<>();
            for (int c = 0; c < row.size(); c++) {
                cells.add(format(table.columns().get(c).kind(), row.get(c)));
            }
            rows.add(cells);
        }
        return rows;
    }

    public static List<String> totals(ReportTable table) {
        if (!table.hasTotals()) {
            return List.of();
        }
        List<Object> totals = table.totals();
        List<String> cells = new ArrayList<>();
        for (int c = 0; c < totals.size(); c++) {
            cells.add(c == 0 && totals.get(0) == null ? "Total"
                    : format(table.columns().get(c).kind(), totals.get(c)));
        }
        return cells;
    }

    public static ReportResponse response(ReportTable table) {
        return new ReportResponse(table.title(), List.copyOf(table.subtitle()),
                table.columns().stream().map(c -> new ReportColumn(c.header(), c.numeric())).toList(),
                rows(table), totals(table), List.copyOf(table.notes()));
    }
}
