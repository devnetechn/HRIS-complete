package com.company.hris.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.company.hris.attendance.domain.RestDays;
import com.company.hris.attendance.domain.ShiftTimes;

class ShiftTimesTest {

    @Test
    void dayShift() {
        ShiftTimes shift = new ShiftTimes(LocalTime.of(8, 0), LocalTime.of(17, 0), LocalTime.of(12, 0), 60, 0);
        assertThat(shift.overnight()).isFalse();
        assertThat(shift.spanMinutes()).isEqualTo(540);
        assertThat(shift.scheduledMinutes()).isEqualTo(480);
    }

    @Test
    void nightShiftEndsNextDayAndItsBreakMayFallAfterMidnight() {
        ShiftTimes shift = new ShiftTimes(LocalTime.of(22, 0), LocalTime.of(7, 0), LocalTime.of(2, 0), 60, 0);
        LocalDate day = LocalDate.of(2026, 3, 2);
        assertThat(shift.overnight()).isTrue();
        assertThat(shift.scheduledMinutes()).isEqualTo(480);
        assertThat(shift.endOn(day)).isEqualTo(LocalDateTime.of(2026, 3, 3, 7, 0));
        assertThat(shift.breakStartOn(day)).isEqualTo(LocalDateTime.of(2026, 3, 3, 2, 0));
    }

    @Test
    void rejectsInvalidShifts() {
        assertThatThrownBy(() -> new ShiftTimes(LocalTime.of(8, 0), LocalTime.of(17, 0), LocalTime.of(7, 0), 60, 0))
                .hasMessageContaining("break");
        assertThatThrownBy(() -> new ShiftTimes(LocalTime.of(8, 0), LocalTime.of(17, 0), LocalTime.of(16, 30), 60, 0))
                .hasMessageContaining("break");
        assertThatThrownBy(() -> new ShiftTimes(LocalTime.of(8, 0), LocalTime.of(17, 0), null, 60, 0))
                .hasMessageContaining("break");
        assertThatThrownBy(() -> new ShiftTimes(LocalTime.of(6, 0), LocalTime.of(23, 0), null, 0, 0))
                .hasMessageContaining("16 hours");
        assertThatThrownBy(() -> new ShiftTimes(LocalTime.of(8, 0), LocalTime.of(8, 0), null, 0, 0))
                .hasMessageContaining("16 hours");
    }

    @Test
    void restDayMaskRoundTrips() {
        Set<DayOfWeek> weekend = EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        int mask = RestDays.toMask(weekend);
        assertThat(mask).isEqualTo(0b110_0000);
        assertThat(RestDays.fromMask(mask)).isEqualTo(weekend);
        assertThat(RestDays.isRestDay(mask, DayOfWeek.SUNDAY)).isTrue();
        assertThat(RestDays.isRestDay(mask, DayOfWeek.MONDAY)).isFalse();
        assertThat(RestDays.toMask(Set.of())).isZero();
        assertThatThrownBy(() -> RestDays.toMask(EnumSet.allOf(DayOfWeek.class)))
                .hasMessageContaining("work day");
    }
}
