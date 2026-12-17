package com.company.hris.desktop.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.company.hris.contracts.employee.DocumentType;
import com.company.hris.contracts.employee.EmploymentChangeType;
import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.contracts.employee.EmploymentType;

class FormatTest {

    @Test
    void enumLabelsReadNaturally() {
        assertThat(Format.label(EmploymentType.PROJECT_BASED)).isEqualTo("Project based");
        assertThat(Format.label(EmploymentStatus.END_OF_CONTRACT)).isEqualTo("End of contract");
        assertThat(Format.label(DocumentType.NBI_CLEARANCE)).isEqualTo("NBI clearance");
        assertThat(Format.label("PAYROLL_READ")).isEqualTo("Payroll read");
        assertThat(Format.label("")).isEqualTo("");
        assertThat(Format.label((String) null)).isEqualTo("");
        assertThat(Format.label(DocumentType.GOVERNMENT_ID)).isEqualTo("Government ID");
        assertThat(Format.label(EmploymentChangeType.HIRED)).isEqualTo("Hired");
        assertThat(Format.label((Enum<?>) null)).isEmpty();
    }

    @Test
    void pesoDatesAndSizes() {
        assertThat(Format.peso(new BigDecimal("1234567.5"))).isEqualTo("PHP 1,234,567.50");
        assertThat(Format.date(LocalDate.of(2026, 12, 16))).isEqualTo("Dec 16, 2026");
        assertThat(Format.dateTime(Instant.parse("2026-12-16T01:30:00Z"))).isEqualTo("Dec 16, 2026 9:30 AM");
        assertThat(Format.fileSize(512)).isEqualTo("512 B");
        assertThat(Format.fileSize(20L * 1024 * 1024)).isEqualTo("20.0 MB");
        assertThat(Format.orDash(" ")).isEqualTo("—");
    }
}
