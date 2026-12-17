package com.company.hris.desktop.util;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Display formatting shared by all screens. Philippine conventions, Manila time. */
public final class Format {

    private static final ZoneId MANILA = ZoneId.of("Asia/Manila");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a", Locale.ENGLISH)
            .withZone(MANILA);

    private Format() {
    }

    public static String date(LocalDate date) {
        return date == null ? "" : DATE.format(date);
    }

    public static String dateTime(Instant instant) {
        return instant == null ? "" : DATE_TIME.format(instant);
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH);

    /** "Mon, Mar 2". */
    public static String day(LocalDate date) {
        return date == null ? "" : DAY.format(date);
    }

    /** "8:00 AM". */
    public static String time(java.time.LocalTime time) {
        return time == null ? "" : TIME.format(time);
    }

    /** Clock time in Manila, with " +1" when it falls on the day after {@code workDate}. */
    public static String time(Instant instant, LocalDate workDate) {
        if (instant == null) {
            return "";
        }
        java.time.LocalDateTime local = java.time.LocalDateTime.ofInstant(instant, MANILA);
        long days = java.time.temporal.ChronoUnit.DAYS.between(workDate, local.toLocalDate());
        String text = TIME.format(local);
        return days == 0 ? text : text + (days > 0 ? " +" : " ") + days;
    }

    /** Minutes as hours and minutes, "7:50"; blank for zero. */
    public static String minutes(int minutes) {
        if (minutes == 0) {
            return "";
        }
        return (minutes / 60) + ":" + String.format(Locale.ENGLISH, "%02d", minutes % 60);
    }

    /**
     * Parses a clock time typed by a user: 24-hour "8:00", "17:30", or 12-hour "5:30 PM".
     *
     * @throws IllegalArgumentException with a message suitable for a form
     */
    public static java.time.LocalTime parseTime(String text) {
        String value = text == null ? "" : text.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
        for (String pattern : new String[] {"H:mm", "h:mm a", "h:mma"}) {
            try {
                return java.time.LocalTime.parse(value, new java.time.format.DateTimeFormatterBuilder()
                        .parseCaseInsensitive().appendPattern(pattern).toFormatter(Locale.ENGLISH));
            } catch (java.time.format.DateTimeParseException ignored) {
                // try the next pattern
            }
        }
        throw new IllegalArgumentException("\"" + (text == null ? "" : text.trim())
                + "\" is not a valid time. Use 24-hour time such as 08:00 or 17:30.");
    }

    /** Leave days without trailing zeros: "2", "0.5", "-1.5"; blank for null. */
    public static String days(BigDecimal days) {
        return days == null ? "" : days.stripTrailingZeros().toPlainString();
    }

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    /** "Mar 3, 2025"; "Mar 3 to Mar 7, 2025" within a year; "Dec 29, 2025 to Jan 2, 2026" across years. */
    public static String dateRange(LocalDate start, LocalDate end) {
        if (start.equals(end)) {
            return date(start);
        }
        return (start.getYear() == end.getYear() ? MONTH_DAY.format(start) : date(start)) + " to " + date(end);
    }

    public static String peso(BigDecimal amount) {
        if (amount == null) {
            return "";
        }
        DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ENGLISH));
        return "PHP " + format.format(amount);
    }

    /** "12,345.67" without a currency, for table columns; blank for null. */
    public static String money(BigDecimal amount) {
        if (amount == null) {
            return "";
        }
        return new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.ENGLISH)).format(amount);
    }

    public static String fileSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.ENGLISH, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.ENGLISH, "%.1f MB", bytes / (1024.0 * 1024));
    }

    private static final java.util.Set<String> ACRONYMS = java.util.Set.of("NBI", "ID", "TIN", "SSS", "CSV", "DTR", "LWOP");

    /** PROJECT_BASED -> "Project based", NBI_CLEARANCE -> "NBI clearance". */
    public static String label(Enum<?> value) {
        return value == null ? "" : label(value.name());
    }

    /** The same for a code sent as text, such as a role or permission code. */
    public static String label(String code) {
        if (code == null || code.isBlank()) {
            return "";
        }
        String[] words = code.split("_");
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            String formatted;
            if (ACRONYMS.contains(word)) {
                formatted = word;
            } else if (i == 0) {
                formatted = word.charAt(0) + word.substring(1).toLowerCase(Locale.ROOT);
            } else {
                formatted = word.toLowerCase(Locale.ROOT);
            }
            text.append(i == 0 ? "" : " ").append(formatted);
        }
        return text.toString();
    }

    public static String orDash(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }
}
