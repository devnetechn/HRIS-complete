package com.company.hris.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.contracts.attendance.PunchType;

class PunchSheetReaderTest {

    @Test
    void readsDateAndTimeCellsAsCompanyTimeAndNumbersAsText() throws IOException {
        PunchCsvParser.Parsed parsed = PunchCsvParser.parseRows(PunchSheetReader.read(workbook(new XSSFWorkbook())));

        assertThat(parsed.errors()).isEmpty();
        assertThat(parsed.rows()).hasSize(3);
        PunchCsvParser.Row first = parsed.rows().get(0);
        assertThat(first.line()).isEqualTo(2);
        assertThat(first.employeeNumber()).isEqualTo("1001");
        assertThat(first.localTime()).isEqualTo(LocalDateTime.of(2026, 3, 2, 7, 58));
        assertThat(first.type()).isEqualTo(PunchType.IN);
        // Excel stores 17:04 as a fraction of a day that can fall a hair short; it must not become 17:03
        assertThat(parsed.rows().get(1).localTime()).isEqualTo(LocalDateTime.of(2026, 3, 2, 17, 4));
        assertThat(parsed.rows().get(1).type()).isEqualTo(PunchType.OUT);
        PunchCsvParser.Row typed = parsed.rows().get(2);
        assertThat(typed.line()).isEqualTo(5);
        assertThat(typed.employeeNumber()).isEqualTo("EMP-00002");
        assertThat(typed.localTime()).isEqualTo(LocalDateTime.of(2026, 3, 3, 17, 4));
    }

    @Test
    void readsTheOlderXlsFormatToo() throws IOException {
        PunchCsvParser.Parsed parsed = PunchCsvParser.parseRows(PunchSheetReader.read(workbook(new HSSFWorkbook())));
        assertThat(parsed.errors()).isEmpty();
        assertThat(parsed.rows()).hasSize(3);
        assertThat(parsed.rows().get(1).localTime()).isEqualTo(LocalDateTime.of(2026, 3, 2, 17, 4));
    }

    @Test
    void recognisesExcelFilesByTheirContent() throws IOException {
        assertThat(PunchSheetReader.isWorkbook(workbook(new XSSFWorkbook()))).isTrue();
        assertThat(PunchSheetReader.isWorkbook(workbook(new HSSFWorkbook()))).isTrue();
        assertThat(PunchSheetReader.isWorkbook("employee_number,date,time\n".getBytes(StandardCharsets.UTF_8))).isFalse();
    }

    @Test
    void aBrokenWorkbookIsRefusedWithAPlainMessage() {
        byte[] broken = {'P', 'K', 3, 4, 1, 2, 3, 4, 5, 6, 7, 8};
        assertThatThrownBy(() -> PunchSheetReader.read(broken))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("INVALID_FILE");
                    assertThat(e.getMessage()).contains("Excel");
                });
    }

    /** Header, two rows typed as Excel dates and times, a blank row, then a row typed as plain text. */
    static byte[] workbook(Workbook book) throws IOException {
        try (book) {
            CellStyle dateStyle = book.createCellStyle();
            dateStyle.setDataFormat(book.createDataFormat().getFormat("m/d/yyyy"));
            CellStyle timeStyle = book.createCellStyle();
            timeStyle.setDataFormat(book.createDataFormat().getFormat("h:mm AM/PM"));
            Sheet sheet = book.createSheet("Punches");
            Row header = sheet.createRow(0);
            String[] names = {"Employee_Number", "Date", "Time", "Type"};
            for (int i = 0; i < names.length; i++) {
                header.createCell(i).setCellValue(names[i]);
            }
            Row in = sheet.createRow(1);
            in.createCell(0).setCellValue(1001);
            in.createCell(1).setCellValue(LocalDate.of(2026, 3, 2));
            in.getCell(1).setCellStyle(dateStyle);
            in.createCell(2).setCellValue((7 * 60 + 58) / 1440.0);
            in.getCell(2).setCellStyle(timeStyle);
            in.createCell(3).setCellValue("IN");
            Row out = sheet.createRow(2);
            out.createCell(0).setCellValue(1001);
            out.createCell(1).setCellValue(LocalDate.of(2026, 3, 2));
            out.getCell(1).setCellStyle(dateStyle);
            out.createCell(2).setCellValue(0.7111111);
            out.getCell(2).setCellStyle(timeStyle);
            out.createCell(3).setCellValue("out");
            Row typed = sheet.createRow(4);
            typed.createCell(0).setCellValue("EMP-00002");
            typed.createCell(1).setCellValue("2026-03-03");
            typed.createCell(2).setCellValue("5:04 PM");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            book.write(bytes);
            return bytes.toByteArray();
        }
    }
}
