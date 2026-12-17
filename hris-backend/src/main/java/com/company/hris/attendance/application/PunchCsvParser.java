package com.company.hris.attendance.application;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.company.hris.contracts.attendance.PunchImportResult.RowError;
import com.company.hris.contracts.attendance.PunchType;

/**
 * Parses the punch import template:
 *
 * <pre>
 * employee_number,date,time,type
 * EMP-00001,2026-03-02,07:58,IN
 * EMP-00001,2026-03-02,17:04,OUT
 * </pre>
 *
 * Columns are matched by header name in any order; {@code type} is optional (IN, OUT or blank).
 * Dates are {@code yyyy-MM-dd} or {@code M/d/yyyy}; times are 24-hour {@code H:mm[:ss]} or 12-hour
 * {@code h:mm[:ss] AM}. Times are local company time. Quoted fields are supported.
 */
final class PunchCsvParser {

    static final int MAX_ROWS = 50_000;
    static final int MAX_REPORTED_ERRORS = 200;

    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter US_DATE = DateTimeFormatter.ofPattern("M/d/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final List<DateTimeFormatter> TIMES = List.of(
            DateTimeFormatter.ofPattern("H:mm"),
            DateTimeFormatter.ofPattern("H:mm:ss"),
            twelveHour("h:mm a"),
            twelveHour("h:mm:ss a"));

    record Row(int line, String employeeNumber, LocalDateTime localTime, PunchType type, String original) {
    }

    record Parsed(List<Row> rows, List<RowError> errors) {
    }

    private PunchCsvParser() {
    }

    private static DateTimeFormatter twelveHour(String pattern) {
        return new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(pattern).toFormatter(Locale.ENGLISH);
    }

    static Parsed parse(String content) {
        String text = content.startsWith("﻿") ? content.substring(1) : content;
        List<List<String>> lines = new ArrayList<>();
        for (String line : text.split("\r\n|\n|\r", -1)) {
            lines.add(split(line));
        }
        return parseRows(lines);
    }

    /**
     * Checks rows of cell text, the first non-blank row being the header. Row {@code i} of the list is
     * line {@code i + 1} of the file, so problems point at the line or spreadsheet row the person sees.
     */
    static Parsed parseRows(List<List<String>> lines) {
        List<Row> rows = new ArrayList<>();
        List<RowError> errors = new ArrayList<>();
        int headerLine = 0;
        while (headerLine < lines.size() && isBlank(lines.get(headerLine))) {
            headerLine++;
        }
        if (headerLine == lines.size()) {
            errors.add(new RowError(1, "The file is empty."));
            return new Parsed(rows, errors);
        }
        Map<String, Integer> columns = new HashMap<>();
        List<String> header = lines.get(headerLine);
        for (int i = 0; i < header.size(); i++) {
            columns.put(header.get(i).trim().toLowerCase(Locale.ROOT), i);
        }
        for (String required : List.of("employee_number", "date", "time")) {
            if (!columns.containsKey(required)) {
                errors.add(new RowError(headerLine + 1, "Missing column \"" + required
                        + "\". The first row must be: employee_number,date,time,type"));
            }
        }
        if (!errors.isEmpty()) {
            return new Parsed(rows, errors);
        }

        int dataRows = 0;
        int problems = 0;
        for (int i = headerLine + 1; i < lines.size(); i++) {
            if (isBlank(lines.get(i))) {
                continue;
            }
            int lineNumber = i + 1;
            if (++dataRows > MAX_ROWS) {
                errors.add(new RowError(lineNumber, "The file has more than " + MAX_ROWS + " rows. Split it."));
                break;
            }
            List<String> fields = lines.get(i);
            String number = field(fields, columns.get("employee_number"));
            String date = field(fields, columns.get("date"));
            String time = field(fields, columns.get("time"));
            String type = columns.containsKey("type") ? field(fields, columns.get("type")) : "";
            String problem = null;
            LocalDateTime when = null;
            PunchType punchType = null;
            if (number.isEmpty()) {
                problem = "Employee number is blank.";
            } else {
                try {
                    when = LocalDateTime.of(parseDate(date), parseTime(time)).withSecond(0).withNano(0);
                    punchType = parseType(type);
                } catch (IllegalArgumentException e) {
                    problem = e.getMessage();
                }
            }
            if (problem != null) {
                if (++problems <= MAX_REPORTED_ERRORS) {
                    errors.add(new RowError(lineNumber, problem));
                }
                continue;
            }
            rows.add(new Row(lineNumber, number.toUpperCase(Locale.ROOT), when, punchType,
                    truncate(date + " " + time, 100)));
        }
        if (problems > MAX_REPORTED_ERRORS) {
            errors.add(new RowError(0, (problems - MAX_REPORTED_ERRORS) + " more rows have problems."));
        }
        if (rows.isEmpty() && errors.isEmpty()) {
            errors.add(new RowError(headerLine + 1, "The file has no punch rows."));
        }
        return new Parsed(rows, errors);
    }

    private static LocalDate parseDate(String value) {
        for (DateTimeFormatter format : List.of(ISO_DATE, US_DATE)) {
            try {
                return LocalDate.parse(value, format);
            } catch (DateTimeParseException ignored) {
                // try the next format
            }
        }
        throw new IllegalArgumentException("Date \"" + value + "\" is not valid. Use yyyy-MM-dd, e.g. 2026-03-02.");
    }

    private static LocalTime parseTime(String value) {
        for (DateTimeFormatter format : TIMES) {
            try {
                return LocalTime.parse(value.toUpperCase(Locale.ROOT), format);
            } catch (DateTimeParseException ignored) {
                // try the next format
            }
        }
        throw new IllegalArgumentException("Time \"" + value + "\" is not valid. Use 24-hour time, e.g. 07:58 or 17:04.");
    }

    private static PunchType parseType(String value) {
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "" -> PunchType.UNKNOWN;
            case "IN", "I", "TIME IN", "TIME-IN", "CHECK IN", "CHECK-IN" -> PunchType.IN;
            case "OUT", "O", "TIME OUT", "TIME-OUT", "CHECK OUT", "CHECK-OUT" -> PunchType.OUT;
            default -> throw new IllegalArgumentException("Type \"" + value + "\" is not valid. Use IN, OUT or leave it blank.");
        };
    }

    private static boolean isBlank(List<String> fields) {
        return fields.stream().allMatch(String::isBlank);
    }

    private static String field(List<String> fields, int index) {
        return index < fields.size() ? fields.get(index).trim() : "";
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    /** Splits one CSV line, honouring double quotes and doubled quotes inside them. */
    static List<String> split(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    current.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        fields.add(current.toString());
        return fields;
    }
}
