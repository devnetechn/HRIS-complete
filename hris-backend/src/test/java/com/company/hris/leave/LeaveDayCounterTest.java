package com.company.hris.leave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import com.company.hris.contracts.leave.LeaveCountBasis;
import com.company.hris.leave.domain.LeaveDayCounter;
import com.company.hris.leave.domain.LeaveDayCounter.DayFacts;
import com.company.hris.leave.domain.LeaveDayCounter.LeaveDate;
import com.company.hris.leave.domain.LeaveDayCounter.LeaveRuleException;

class LeaveDayCounterTest {

    static final LocalDate MON = LocalDate.of(2026, 3, 2);
    static final LocalDate HOLIDAY = MON.plusDays(2);

    /** Monday to Friday schedule, weekends off, a regular holiday on Wednesday. */
    static final Function<LocalDate, DayFacts> WEEKDAYS = date -> new DayFacts(true, true,
            date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY,
            date.equals(HOLIDAY));

    @Test
    void workDaysSkipRestDaysAndHolidays() {
        List<LeaveDate> dates = LeaveDayCounter.count(MON, MON.plusDays(7), false, LeaveCountBasis.WORK_DAYS, WEEKDAYS);
        // Mon, Tue, Thu, Fri, next Mon
        assertThat(dates).extracting(LeaveDate::date)
                .containsExactly(MON, MON.plusDays(1), MON.plusDays(3), MON.plusDays(4), MON.plusDays(7));
        assertThat(LeaveDayCounter.total(dates)).isEqualByComparingTo("5");
    }

    @Test
    void calendarDaysCountEveryDate() {
        List<LeaveDate> dates = LeaveDayCounter.count(MON, MON.plusDays(6), false, LeaveCountBasis.CALENDAR_DAYS,
                date -> new DayFacts(true, false, false, false));
        assertThat(LeaveDayCounter.total(dates)).isEqualByComparingTo("7");
    }

    @Test
    void halfDayIsOneDateOnly() {
        List<LeaveDate> half = LeaveDayCounter.count(MON, MON, true, LeaveCountBasis.WORK_DAYS, WEEKDAYS);
        assertThat(LeaveDayCounter.total(half)).isEqualByComparingTo("0.5");
        assertCode(() -> LeaveDayCounter.count(MON, MON.plusDays(1), true, LeaveCountBasis.WORK_DAYS, WEEKDAYS),
                "INVALID_HALF_DAY");
        assertCode(() -> LeaveDayCounter.count(HOLIDAY, HOLIDAY, true, LeaveCountBasis.WORK_DAYS, WEEKDAYS),
                "NO_WORK_DAYS");
    }

    @Test
    void rejectsUnusableRanges() {
        LocalDate saturday = MON.plusDays(5);
        assertCode(() -> LeaveDayCounter.count(saturday, saturday.plusDays(1), false, LeaveCountBasis.WORK_DAYS,
                WEEKDAYS), "NO_WORK_DAYS");
        assertCode(() -> LeaveDayCounter.count(MON, MON.minusDays(1), false, LeaveCountBasis.WORK_DAYS, WEEKDAYS),
                "INVALID_RANGE");
        assertCode(() -> LeaveDayCounter.count(MON, MON.plusDays(LeaveDayCounter.MAX_SPAN_DAYS), false,
                LeaveCountBasis.CALENDAR_DAYS, WEEKDAYS), "INVALID_RANGE");
        assertCode(() -> LeaveDayCounter.count(MON, MON.plusDays(1), false, LeaveCountBasis.WORK_DAYS,
                date -> new DayFacts(true, !date.equals(MON.plusDays(1)), false, false)), "NO_SCHEDULE");
        assertCode(() -> LeaveDayCounter.count(MON, MON.plusDays(1), false, LeaveCountBasis.CALENDAR_DAYS,
                date -> new DayFacts(date.equals(MON), true, false, false)), "NOT_EMPLOYED");
    }

    private static void assertCode(Runnable call, String code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(LeaveRuleException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }
}
