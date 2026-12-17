package com.company.hris.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import com.company.hris.contracts.reports.ReportResponse;
import com.company.hris.reports.application.ReportFormat;
import com.company.hris.reports.domain.ReportTable;
import com.company.hris.reports.domain.ReportTable.Kind;
import com.company.hris.reports.infrastructure.PdfReportWriter;
import com.company.hris.reports.infrastructure.XlsxReportWriter;

class ReportWritersTest {

    static ReportTable sample() {
        return new ReportTable("sample", "Sample Report").subtitle("Apr 2025")
                .column("Name", Kind.TEXT, 20).column("Undertime", Kind.MINUTES, 4)
                .column("Amount", Kind.MONEY, 6).columnNoTotal("Rate", Kind.MONEY, 6).column("Day", Kind.DATE, 6)
                .row("Cruz, Juan", 75, new BigDecimal("1234.5"), new BigDecimal("500"), LocalDate.of(2025, 4, 1))
                .row("=HYPERLINK(\"x\")", 30, new BigDecimal("-0.5"), null, null)
                .note("A note.");
    }

    @Test
    void totalsAddOnlyTotalledColumns() {
        ReportResponse response = ReportFormat.response(sample());
        assertThat(response.totals()).containsExactly("Total", "1:45", "1,234.00", "", "");
        assertThat(response.rows().getFirst()).containsExactly("Cruz, Juan", "1:15", "1,234.50", "500.00", "Apr 1, 2025");
        assertThatThrownBy(() -> sample().row("too few")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void excelKeepsTypesAndNeverWritesFormulas() throws Exception {
        byte[] bytes = new XlsxReportWriter().write(sample(), "Company", "Generated now");
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            var sheet = book.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Company");
            var header = sheet.getRow(5);
            assertThat(header.getCell(1).getStringCellValue()).isEqualTo("Undertime");
            var first = sheet.getRow(6);
            assertThat(first.getCell(1).getNumericCellValue() * 1440).isEqualTo(75.0);
            assertThat(first.getCell(1).getCellStyle().getDataFormatString()).isEqualTo("[h]:mm");
            assertThat(first.getCell(2).getNumericCellValue()).isEqualTo(1234.5);
            var injected = sheet.getRow(7).getCell(0);
            assertThat(injected.getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
            assertThat(injected.getStringCellValue()).startsWith("=HYPERLINK");
            assertThat(sheet.getRow(8).getCell(2).getNumericCellValue()).isEqualTo(1234.0);
        }
    }

    @Test
    void pdfHeadersWrapBetweenWordsOnly() throws Exception {
        ReportTable table = new ReportTable("narrow", "Narrow").column("Date", Kind.DATE, 11)
                .column("Undertime", Kind.MINUTES, 1).column("Approved OT", Kind.MINUTES, 1)
                .column("PhilHealth", Kind.MONEY, 1).column("Name", Kind.TEXT, 40);
        int[] widths = PdfReportWriter.widths(table, 539, 8.5f);
        assertThat(java.util.Arrays.stream(widths).sum()).isEqualTo(539);
        // "Undertime" and "PhilHealth" are 9 and 10 characters at about 5.3 points each
        assertThat(widths[1]).isGreaterThanOrEqualTo(55);
        assertThat(widths[3]).isGreaterThanOrEqualTo(60);
        assertThat(widths[4]).isGreaterThan(widths[1]);

        byte[] pdf = new PdfReportWriter().write(sample(), "Company", "Generated now");
        String text = new com.lowagie.text.pdf.parser.PdfTextExtractor(new com.lowagie.text.pdf.PdfReader(pdf))
                .getTextFromPage(1);
        assertThat(text).contains("Sample Report", "Undertime", "1:45", "A note.");
    }

    @Test
    void emptyReportsStillRender() throws Exception {
        ReportTable empty = new ReportTable("empty", "Empty").column("Name", Kind.TEXT, 10).column("Amount", Kind.MONEY, 5);
        assertThat(ReportFormat.response(empty).totals()).isEmpty();
        assertThat(new XlsxReportWriter().write(empty, "C", "G")).isNotEmpty();
        String text = new com.lowagie.text.pdf.parser.PdfTextExtractor(new com.lowagie.text.pdf.PdfReader(
                new PdfReportWriter().write(empty, "C", "G"))).getTextFromPage(1);
        assertThat(text).contains("No records for the chosen filters.");
    }
}
