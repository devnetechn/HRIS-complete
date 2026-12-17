package com.company.hris.attendance.application;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import com.company.hris.common.error.BusinessRuleException;

/**
 * Reads the first sheet of an Excel workbook (.xlsx or the older .xls) as rows of cell text, in the same
 * shape {@link PunchCsvParser} reads a CSV. Cells Excel holds as dates or times are written out as
 * {@code yyyy-MM-dd} and {@code HH:mm:ss}, so they are read as typed rather than as Excel's day numbers.
 * Other cells are shown the way Excel shows them, so an employee number formatted as 00012 stays 00012.
 * Formulas give the value Excel last saved with them.
 */
final class PunchSheetReader {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private PunchSheetReader() {
    }

    /** True for an .xlsx or .xls file, judged by its first bytes rather than its name. */
    static boolean isWorkbook(byte[] bytes) {
        FileMagic magic = FileMagic.valueOf(Arrays.copyOf(bytes, Math.min(bytes.length, 44)));
        return magic == FileMagic.OOXML || magic == FileMagic.OLE2;
    }

    static List<List<String>> read(byte[] bytes) {
        try (Workbook book = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            List<List<String>> lines = new ArrayList<>();
            if (book.getNumberOfSheets() == 0) {
                return lines;
            }
            Sheet sheet = book.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                List<String> cells = new ArrayList<>();
                if (row != null) {
                    for (int c = 0; c < row.getLastCellNum(); c++) {
                        cells.add(text(row.getCell(c), formatter));
                    }
                }
                lines.add(cells);
            }
            return lines;
        } catch (EncryptedDocumentException e) {
            throw new BusinessRuleException("INVALID_FILE",
                    "The Excel file is password-protected. Remove the password and import it again.");
        } catch (IOException | RuntimeException e) {
            throw new BusinessRuleException("INVALID_FILE",
                    "The Excel file could not be read. Open it in Excel, save it as .xlsx and import it again.");
        }
    }

    private static String text(Cell cell, DataFormatter formatter) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        return switch (type) {
            case STRING -> cell.getStringCellValue();
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case ERROR -> FormulaError.forInt(cell.getErrorCellValue()).getString();
            case NUMERIC -> DateUtil.isCellDateFormatted(cell)
                    ? dateOrTime(cell)
                    : formatter.formatRawCellContents(cell.getNumericCellValue(),
                            cell.getCellStyle().getDataFormat(), cell.getCellStyle().getDataFormatString());
            default -> "";
        };
    }

    /** A time alone is below one day; a date alone has no fraction. Both together cannot fill one column. */
    private static String dateOrTime(Cell cell) {
        double value = cell.getNumericCellValue();
        // Excel keeps times as fractions of a day, so 17:04 can come back as 17:03:59.999
        LocalDateTime when = cell.getLocalDateTimeCellValue().plusNanos(500_000_000).truncatedTo(ChronoUnit.SECONDS);
        if (value < 1) {
            return when.toLocalTime().format(TIME);
        }
        if (value == Math.floor(value)) {
            return when.toLocalDate().format(DATE);
        }
        return when.toLocalDate().format(DATE) + " " + when.toLocalTime().format(TIME);
    }
}
