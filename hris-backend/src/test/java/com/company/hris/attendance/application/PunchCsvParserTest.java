package com.company.hris.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.company.hris.contracts.attendance.PunchType;

class PunchCsvParserTest {

    @Test
    void readsColumnsByNameInAnyOrder() {
        PunchCsvParser.Parsed parsed = PunchCsvParser.parse("TYPE,Time,Date,Employee_Number\nin,7:05 am,2026-03-02,emp-1\n");
        assertThat(parsed.errors()).isEmpty();
        PunchCsvParser.Row row = parsed.rows().getFirst();
        assertThat(row.employeeNumber()).isEqualTo("EMP-1");
        assertThat(row.localTime()).isEqualTo(LocalDateTime.of(2026, 3, 2, 7, 5));
        assertThat(row.type()).isEqualTo(PunchType.IN);
        assertThat(row.line()).isEqualTo(2);
    }

    @Test
    void handlesQuotesAndCommasInsideThem() {
        assertThat(PunchCsvParser.split("\"a,b\",\"say \"\"hi\"\"\",c")).containsExactly("a,b", "say \"hi\"", "c");
    }

    @Test
    void reportsEachBadRowWithItsLineNumber() {
        PunchCsvParser.Parsed parsed = PunchCsvParser.parse("employee_number,date,time,type\n"
                + ",2026-03-02,08:00,\n"
                + "E1,2026-02-30,08:00,\n"
                + "E1,2026-03-02,8am,\n"
                + "E1,2026-03-02,08:00,LUNCH\n"
                + "E1,2026-03-02,08:00:59,\n");
        assertThat(parsed.errors()).extracting(e -> e.line()).containsExactly(2, 3, 4, 5);
        assertThat(parsed.rows()).hasSize(1);
        assertThat(parsed.rows().getFirst().localTime().getSecond()).isZero();
        assertThat(parsed.rows().getFirst().type()).isEqualTo(PunchType.UNKNOWN);
    }

    @Test
    void emptyFilesAndMissingRowsAreErrors() {
        assertThat(PunchCsvParser.parse("").errors()).singleElement().extracting(e -> e.message()).asString()
                .contains("empty");
        assertThat(PunchCsvParser.parse("employee_number,date,time\n\n").errors()).singleElement()
                .extracting(e -> e.message()).asString().contains("no punch rows");
    }
}
