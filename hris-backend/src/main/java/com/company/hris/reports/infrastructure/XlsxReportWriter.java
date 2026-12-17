package com.company.hris.reports.infrastructure;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import com.company.hris.reports.application.ReportFormat;
import com.company.hris.reports.domain.ReportTable;
import com.company.hris.reports.domain.ReportTable.Kind;

/**
 * Writes a report as an Excel workbook. Numbers, dates and times stay typed so they can be summed
 * and sorted; text is always written as text, never as a formula.
 */
@Component
public class XlsxReportWriter {

    public byte[] write(ReportTable table, String companyName, String generatedText) {
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            book.getProperties().getCoreProperties().setTitle(table.title());
            Sheet sheet = book.createSheet(sheetName(table.title()));
            Styles styles = new Styles(book);
            int columns = table.columns().size();
            int r = 0;
            r = text(sheet, r, companyName, styles.company, columns);
            r = text(sheet, r, table.title(), styles.title, columns);
            for (String line : table.subtitle()) {
                r = text(sheet, r, line, styles.muted, columns);
            }
            r = text(sheet, r, generatedText, styles.muted, columns);
            r++;

            int headerRow = r;
            Row header = sheet.createRow(r++);
            for (int c = 0; c < columns; c++) {
                ReportTable.Column column = table.columns().get(c);
                Cell cell = header.createCell(c);
                cell.setCellValue(column.header());
                cell.setCellStyle(column.numeric() ? styles.headerRight : styles.header);
                sheet.setColumnWidth(c, Math.min(255, Math.max(8, column.width() + 2)) * 256);
            }
            for (List<Object> values : table.rows()) {
                Row row = sheet.createRow(r++);
                for (int c = 0; c < columns; c++) {
                    value(row.createCell(c), table.columns().get(c).kind(), values.get(c), styles, false);
                }
            }
            if (table.hasTotals()) {
                List<Object> totals = table.totals();
                Row row = sheet.createRow(r++);
                for (int c = 0; c < columns; c++) {
                    Cell cell = row.createCell(c);
                    if (c == 0 && totals.get(0) == null) {
                        cell.setCellValue("Total");
                        cell.setCellStyle(styles.totalText);
                    } else {
                        value(cell, table.columns().get(c).kind(), totals.get(c), styles, true);
                    }
                }
            }
            if (!table.rows().isEmpty()) {
                sheet.setAutoFilter(new CellRangeAddress(headerRow, headerRow + table.rows().size(), 0, columns - 1));
            }
            sheet.createFreezePane(0, headerRow + 1);
            r++;
            for (String note : table.notes()) {
                r = text(sheet, r, note, styles.muted, columns);
            }
            sheet.getPrintSetup().setLandscape(table.isLandscape());
            sheet.getPrintSetup().setFitWidth((short) 1);
            sheet.getPrintSetup().setFitHeight((short) 0);
            sheet.setFitToPage(true);
            sheet.setRepeatingRows(new CellRangeAddress(headerRow, headerRow, 0, columns - 1));
            book.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String sheetName(String title) {
        String name = title.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
        return name.length() > 31 ? name.substring(0, 31) : name;
    }

    private static int text(Sheet sheet, int r, String text, CellStyle style, int columns) {
        Row row = sheet.createRow(r);
        Cell cell = row.createCell(0);
        cell.setCellValue(text);
        cell.setCellStyle(style);
        return r + 1;
    }

    private static void value(Cell cell, Kind kind, Object value, Styles styles, boolean total) {
        if (value == null) {
            cell.setCellStyle(total ? styles.totalText : styles.text);
            return;
        }
        switch (kind) {
            case TEXT -> {
                cell.setCellValue(value.toString());
                cell.setCellStyle(total ? styles.totalText : styles.text);
            }
            case DATE -> {
                cell.setCellValue((LocalDate) value);
                cell.setCellStyle(styles.date);
            }
            case DATETIME -> {
                cell.setCellValue(((Instant) value).atZone(ReportFormat.MANILA).toLocalDateTime());
                cell.setCellStyle(styles.dateTime);
            }
            case MONEY -> {
                cell.setCellValue(((BigDecimal) value).doubleValue());
                cell.setCellStyle(total ? styles.totalMoney : styles.money);
            }
            case NUMBER -> {
                cell.setCellValue(((BigDecimal) value).doubleValue());
                cell.setCellStyle(total ? styles.totalNumber : styles.number);
            }
            case INTEGER -> {
                cell.setCellValue(((Number) value).doubleValue());
                cell.setCellStyle(total ? styles.totalInteger : styles.integer);
            }
            case MINUTES -> {
                cell.setCellValue(((Number) value).doubleValue() / 1440d);
                cell.setCellStyle(total ? styles.totalMinutes : styles.minutes);
            }
        }
    }

    private static final class Styles {
        final CellStyle company;
        final CellStyle title;
        final CellStyle muted;
        final CellStyle header;
        final CellStyle headerRight;
        final CellStyle text;
        final CellStyle date;
        final CellStyle dateTime;
        final CellStyle money;
        final CellStyle number;
        final CellStyle integer;
        final CellStyle minutes;
        final CellStyle totalText;
        final CellStyle totalMoney;
        final CellStyle totalNumber;
        final CellStyle totalInteger;
        final CellStyle totalMinutes;

        Styles(XSSFWorkbook book) {
            Font bold = book.createFont();
            bold.setBold(true);
            Font big = book.createFont();
            big.setBold(true);
            big.setFontHeightInPoints((short) 14);
            Font grey = book.createFont();
            grey.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
            Font white = book.createFont();
            white.setBold(true);
            white.setColor(IndexedColors.WHITE.getIndex());

            company = book.createCellStyle();
            company.setFont(bold);
            title = book.createCellStyle();
            title.setFont(big);
            muted = book.createCellStyle();
            muted.setFont(grey);
            header = book.createCellStyle();
            header.setFont(white);
            header.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setWrapText(true);
            headerRight = book.createCellStyle();
            headerRight.cloneStyleFrom(header);
            headerRight.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.RIGHT);
            text = book.createCellStyle();
            var formats = book.createDataFormat();
            date = format(book, formats.getFormat("mmm d, yyyy"), false, bold);
            dateTime = format(book, formats.getFormat("mmm d, yyyy h:mm AM/PM"), false, bold);
            money = format(book, formats.getFormat("#,##0.00"), false, bold);
            number = format(book, formats.getFormat("#,##0.0#"), false, bold);
            integer = format(book, formats.getFormat("0"), false, bold);
            minutes = format(book, formats.getFormat("[h]:mm"), false, bold);
            totalText = book.createCellStyle();
            totalText.setFont(bold);
            totalText.setBorderTop(BorderStyle.THIN);
            totalMoney = format(book, formats.getFormat("#,##0.00"), true, bold);
            totalNumber = format(book, formats.getFormat("#,##0.0#"), true, bold);
            totalInteger = format(book, formats.getFormat("0"), true, bold);
            totalMinutes = format(book, formats.getFormat("[h]:mm"), true, bold);
        }

        private static CellStyle format(XSSFWorkbook book, short format, boolean total, Font bold) {
            CellStyle style = book.createCellStyle();
            style.setDataFormat(format);
            if (total) {
                style.setFont(bold);
                style.setBorderTop(BorderStyle.THIN);
            }
            return style;
        }
    }
}
