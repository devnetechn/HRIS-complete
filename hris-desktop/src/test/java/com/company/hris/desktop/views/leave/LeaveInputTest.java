package com.company.hris.desktop.views.leave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.company.hris.desktop.util.Format;

class LeaveInputTest {

    @Test
    void creditDaysAcceptWholeAndHalfDaysOnly() {
        assertThat(CreditDialog.parseDays("5")).isEqualByComparingTo("5");
        assertThat(CreditDialog.parseDays(" -1.5 ")).isEqualByComparingTo("-1.5");
        assertThat(CreditDialog.parseDays("2.50")).isEqualByComparingTo("2.5");
        assertThat(CreditDialog.parseDays("2.50").scale()).isEqualTo(1);
        assertThatThrownBy(() -> CreditDialog.parseDays("1.25")).hasMessageContaining("half days");
        assertThatThrownBy(() -> CreditDialog.parseDays("five")).hasMessageContaining("not a number");
        assertThatThrownBy(() -> CreditDialog.parseDays("1000")).hasMessageContaining("999");
    }

    @Test
    void daysAndRangesFormatPlainly() {
        assertThat(Format.days(new BigDecimal("2.0"))).isEqualTo("2");
        assertThat(Format.days(new BigDecimal("0.5"))).isEqualTo("0.5");
        assertThat(Format.days(new BigDecimal("10.0"))).isEqualTo("10");
        assertThat(Format.days(null)).isEmpty();
        LocalDate day = LocalDate.of(2026, 3, 2);
        assertThat(Format.dateRange(day, day)).isEqualTo("Mar 2, 2026");
        assertThat(Format.dateRange(day, day.plusDays(4))).isEqualTo("Mar 2 to Mar 6, 2026");
        assertThat(Format.dateRange(LocalDate.of(2025, 12, 29), LocalDate.of(2026, 1, 2)))
                .isEqualTo("Dec 29, 2025 to Jan 2, 2026");
    }
}
