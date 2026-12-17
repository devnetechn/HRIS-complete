package com.company.hris.attendance;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.company.hris.attendance.domain.DtrCalculator;
import com.company.hris.attendance.domain.DtrCalculator.DayPlan;
import com.company.hris.attendance.domain.DtrCalculator.LeaveDay;
import com.company.hris.attendance.domain.DtrCalculator.Punch;
import com.company.hris.attendance.domain.ShiftTimes;
import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.attendance.DtrStatus;
import com.company.hris.contracts.attendance.DtrTotals;
import com.company.hris.contracts.attendance.HolidayType;
import com.company.hris.contracts.attendance.PunchType;

class DtrCalculatorTest {

    static final ZoneId MANILA = ZoneId.of("Asia/Manila");
    static final LocalDate MON = LocalDate.of(2026, 3, 2);
    static final Instant LATER = Instant.parse("2027-01-01T00:00:00Z");

    static final ShiftTimes DAY = new ShiftTimes(LocalTime.of(8, 0), LocalTime.of(17, 0), LocalTime.of(12, 0), 60, 5);
    static final ShiftTimes NIGHT = new ShiftTimes(LocalTime.of(22, 0), LocalTime.of(6, 0), LocalTime.of(2, 0), 60, 0);
    static final ShiftTimes MID = new ShiftTimes(LocalTime.of(14, 0), LocalTime.of(23, 0), LocalTime.of(18, 0), 60, 0);

    static DayPlan work(LocalDate date, ShiftTimes shift) {
        return new DayPlan(date, shift, "S", false, null, null, true);
    }

    static Punch at(LocalDate date, int hour, int minute) {
        return new Punch(LocalDateTime.of(date, LocalTime.of(hour, minute)).atZone(MANILA).toInstant(), PunchType.UNKNOWN);
    }

    static DtrDayResponse one(DayPlan plan, Punch... punches) {
        return one(plan, LATER, punches);
    }

    static DtrDayResponse one(DayPlan plan, Instant now, Punch... punches) {
        DayPlan next = new DayPlan(plan.date().plusDays(1), plan.shift(), "S", false, null, null, true);
        return DtrCalculator.compute(List.of(plan, next), List.of(punches), MANILA, now).getFirst();
    }

    @Test
    void fullDayOnTime() {
        DtrDayResponse day = one(work(MON, DAY), at(MON, 7, 55), at(MON, 17, 0));
        assertThat(day.status()).isEqualTo(DtrStatus.PRESENT);
        assertThat(day.regularMinutes()).isEqualTo(480);
        assertThat(day.lateMinutes()).isZero();
        assertThat(day.undertimeMinutes()).isZero();
        assertThat(day.overtimeMinutes()).isZero();
        assertThat(day.punchCount()).isEqualTo(2);
    }

    @Test
    void arrivalWithinGraceIsOnTimeButBeyondGraceCountsEveryMinute() {
        assertThat(one(work(MON, DAY), at(MON, 8, 5), at(MON, 17, 0)))
                .extracting(DtrDayResponse::lateMinutes, DtrDayResponse::regularMinutes).containsExactly(0, 480);
        assertThat(one(work(MON, DAY), at(MON, 8, 10), at(MON, 17, 0)))
                .extracting(DtrDayResponse::lateMinutes, DtrDayResponse::regularMinutes).containsExactly(10, 470);
    }

    @Test
    void secondsAreIgnored() {
        Punch in = new Punch(LocalDateTime.of(MON, LocalTime.of(8, 5, 59)).atZone(MANILA).toInstant(), PunchType.IN);
        assertThat(one(work(MON, DAY), in, at(MON, 17, 0)).lateMinutes()).isZero();
    }

    @Test
    void leavingEarlyIsUndertime() {
        DtrDayResponse day = one(work(MON, DAY), at(MON, 8, 0), at(MON, 16, 30));
        assertThat(day.undertimeMinutes()).isEqualTo(30);
        assertThat(day.regularMinutes()).isEqualTo(450);
    }

    @Test
    void breakIsNeitherWorkedNorLate() {
        DtrDayResponse day = one(work(MON, DAY), at(MON, 12, 30), at(MON, 17, 0));
        assertThat(day.lateMinutes()).isEqualTo(240);
        assertThat(day.regularMinutes()).isEqualTo(240);

        DtrDayResponse halfDay = one(work(MON, DAY), at(MON, 8, 0), at(MON, 12, 30));
        assertThat(halfDay.regularMinutes()).isEqualTo(240);
        assertThat(halfDay.undertimeMinutes()).isEqualTo(240);
    }

    @Test
    void lateUndertimeAndRegularAlwaysAddUpToTheScheduledMinutes() {
        for (int inHour = 6; inHour <= 18; inHour++) {
            for (int outHour = inHour + 1; outHour <= 20; outHour++) {
                DtrDayResponse day = one(work(MON, DAY), at(MON, inHour, 17), at(MON, outHour, 41));
                assertThat(day.regularMinutes() + day.lateMinutes() + day.undertimeMinutes())
                        .as("in %d:17 out %d:41", inHour, outHour).isEqualTo(480);
            }
        }
    }

    @Test
    void timeAfterShiftEndIsOvertimeAndEarlyArrivalIsNot() {
        DtrDayResponse day = one(work(MON, DAY), at(MON, 6, 0), at(MON, 18, 30));
        assertThat(day.overtimeMinutes()).isEqualTo(90);
        assertThat(day.regularMinutes()).isEqualTo(480);
        assertThat(day.nightOvertimeMinutes()).isZero();
    }

    @Test
    void nightShiftBelongsToTheDateItStartedAndEarnsNightDifferential() {
        LocalDate tue = MON.plusDays(1);
        List<DtrDayResponse> days = DtrCalculator.compute(
                List.of(work(MON, NIGHT), work(tue, NIGHT), work(tue.plusDays(1), NIGHT)),
                List.of(at(MON, 21, 50), at(tue, 6, 0), at(tue, 22, 0), at(tue.plusDays(1), 7, 0)),
                MANILA, LATER);

        DtrDayResponse monday = days.get(0);
        assertThat(monday.status()).isEqualTo(DtrStatus.PRESENT);
        assertThat(monday.regularMinutes()).isEqualTo(420);
        assertThat(monday.nightRegularMinutes()).isEqualTo(420);
        assertThat(monday.overtimeMinutes()).isZero();

        DtrDayResponse tuesday = days.get(1);
        assertThat(tuesday.regularMinutes()).isEqualTo(420);
        assertThat(tuesday.overtimeMinutes()).isEqualTo(60);
        assertThat(tuesday.nightOvertimeMinutes()).as("06:00-07:00 is outside the night window").isZero();
    }

    @Test
    void overtimeAfterTenPmIsNightOvertime() {
        DtrDayResponse day = one(work(MON, MID), at(MON, 14, 0), at(MON.plusDays(1), 0, 30));
        assertThat(day.regularMinutes()).isEqualTo(480);
        assertThat(day.nightRegularMinutes()).isEqualTo(60);
        assertThat(day.overtimeMinutes()).isEqualTo(90);
        assertThat(day.nightOvertimeMinutes()).isEqualTo(90);
    }

    @Test
    void windowStartsFourHoursBeforeTheShift() {
        List<DtrDayResponse> days = DtrCalculator.compute(
                List.of(work(MON.minusDays(1), DAY), work(MON, DAY), work(MON.plusDays(1), DAY)),
                List.of(at(MON, 3, 59), at(MON, 4, 0), at(MON, 17, 0)), MANILA, LATER);
        assertThat(days.get(0).punchCount()).isEqualTo(1);
        assertThat(days.get(1).punchCount()).isEqualTo(2);
        assertThat(days.get(1).timeIn()).isEqualTo(at(MON, 4, 0).time());
    }

    @Test
    void noPunchesIsAbsentOnlyAfterTheDayHasEnded() {
        assertThat(one(work(MON, DAY)).status()).isEqualTo(DtrStatus.ABSENT);
        Instant mondayNoon = at(MON, 12, 0).time();
        assertThat(one(work(MON, DAY), mondayNoon).status()).isEqualTo(DtrStatus.PENDING);
    }

    @Test
    void singlePunchIsIncompleteAndKeepsItsSide() {
        DtrDayResponse missingOut = one(work(MON, DAY), at(MON, 8, 0));
        assertThat(missingOut.status()).isEqualTo(DtrStatus.INCOMPLETE);
        assertThat(missingOut.timeIn()).isNotNull();
        assertThat(missingOut.timeOut()).isNull();
        assertThat(missingOut.regularMinutes()).isZero();

        Punch out = new Punch(at(MON, 17, 0).time(), PunchType.OUT);
        DtrDayResponse missingIn = one(work(MON, DAY), out);
        assertThat(missingIn.timeIn()).isNull();
        assertThat(missingIn.timeOut()).isNotNull();

        assertThat(one(work(MON, DAY), at(MON, 12, 0).time(), at(MON, 8, 0)).status()).isEqualTo(DtrStatus.PENDING);
    }

    @Test
    void doubleTapIsOnePunch() {
        DtrDayResponse day = one(work(MON, DAY), at(MON, 8, 0), at(MON, 8, 3));
        assertThat(day.status()).isEqualTo(DtrStatus.INCOMPLETE);
        assertThat(day.punchCount()).isEqualTo(2);
    }

    @Test
    void restDayWorkHasNoLateOrUndertime() {
        DayPlan rest = new DayPlan(MON, DAY, "S", true, null, null, true);
        assertThat(one(rest).status()).isEqualTo(DtrStatus.REST_DAY);
        DtrDayResponse worked = one(rest, at(MON, 9, 0), at(MON, 13, 0));
        assertThat(worked.status()).isEqualTo(DtrStatus.REST_DAY_WORKED);
        assertThat(worked.regularMinutes()).isEqualTo(180);
        assertThat(worked.lateMinutes()).isZero();
        assertThat(worked.undertimeMinutes()).isZero();
    }

    @Test
    void holidays() {
        DayPlan regular = new DayPlan(MON, DAY, "S", false, HolidayType.REGULAR, "Araw ng Kagitingan", true);
        assertThat(one(regular).status()).isEqualTo(DtrStatus.HOLIDAY);
        DtrDayResponse worked = one(regular, at(MON, 9, 0), at(MON, 17, 0));
        assertThat(worked.status()).isEqualTo(DtrStatus.HOLIDAY_WORKED);
        assertThat(worked.lateMinutes()).isZero();
        assertThat(worked.holidayName()).isEqualTo("Araw ng Kagitingan");

        DayPlan specialWorking = new DayPlan(MON, DAY, "S", false, HolidayType.SPECIAL_WORKING, "x", true);
        assertThat(one(specialWorking).status()).isEqualTo(DtrStatus.ABSENT);
        assertThat(one(specialWorking, at(MON, 8, 30), at(MON, 17, 0)).lateMinutes()).isEqualTo(30);
    }

    @Test
    void notEmployedAndNoScheduleComputeNoMinutes() {
        DayPlan notEmployed = new DayPlan(MON, DAY, "S", false, null, null, false);
        DtrDayResponse day = one(notEmployed, at(MON, 8, 0), at(MON, 17, 0));
        assertThat(day.status()).isEqualTo(DtrStatus.NOT_EMPLOYED);
        assertThat(day.regularMinutes()).isZero();

        DayPlan unscheduled = new DayPlan(MON, null, null, false, null, null, true);
        DayPlan next = new DayPlan(MON.plusDays(1), null, null, false, null, null, true);
        DtrDayResponse free = DtrCalculator.compute(List.of(unscheduled, next),
                List.of(at(MON, 0, 30), at(MON, 23, 30)), MANILA, LATER).getFirst();
        assertThat(free.status()).isEqualTo(DtrStatus.NO_SCHEDULE);
        assertThat(free.punchCount()).isEqualTo(2);
        assertThat(free.shiftCode()).isNull();
    }

    @Test
    void totalsCountStatusesAndSumMinutes() {
        List<DayPlan> plans = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            plans.add(work(MON.plusDays(i), DAY));
        }
        List<DtrDayResponse> days = DtrCalculator.compute(plans,
                List.of(at(MON, 8, 20), at(MON, 18, 0), at(MON.plusDays(1), 8, 0)), MANILA, LATER);
        DtrTotals totals = DtrCalculator.totals(days);
        assertThat(days).hasSize(3);
        assertThat(totals.daysPresent()).isEqualTo(1);
        assertThat(totals.daysIncomplete()).isEqualTo(1);
        assertThat(totals.daysAbsent()).isEqualTo(1);
        assertThat(totals.lateMinutes()).isEqualTo(20);
        assertThat(totals.overtimeMinutes()).isEqualTo(60);
        assertThat(totals.regularMinutes()).isEqualTo(460);
    }

    @Test
    void fullDayLeaveReplacesAbsenceButHalfDayDoesNot() {
        LeaveDay vacation = new LeaveDay("VL", BigDecimal.ONE, true);
        DayPlan onLeave = new DayPlan(MON, DAY, "S", false, null, null, true, vacation);
        DtrDayResponse day = one(onLeave);
        assertThat(day.status()).isEqualTo(DtrStatus.ON_LEAVE);
        assertThat(day.leaveCode()).isEqualTo("VL");
        assertThat(day.leaveDays()).isEqualByComparingTo("1");

        // worked anyway: the punches win, the leave stays visible for review
        DtrDayResponse worked = one(onLeave, at(MON, 8, 0), at(MON, 17, 0));
        assertThat(worked.status()).isEqualTo(DtrStatus.PRESENT);
        assertThat(worked.leaveCode()).isEqualTo("VL");

        LeaveDay half = new LeaveDay("VL", new BigDecimal("0.5"), true);
        DayPlan halfDay = new DayPlan(MON, DAY, "S", false, null, null, true, half);
        assertThat(one(halfDay).status()).isEqualTo(DtrStatus.ABSENT);
        DtrDayResponse morningOff = one(halfDay, at(MON, 13, 0), at(MON, 17, 0));
        assertThat(morningOff.status()).isEqualTo(DtrStatus.PRESENT);
        assertThat(morningOff.lateMinutes()).isEqualTo(240);
        assertThat(morningOff.leaveDays()).isEqualByComparingTo("0.5");

        // calendar-day leave over a rest day keeps the rest-day status
        DayPlan restOnLeave = new DayPlan(MON, DAY, "S", true, null, null, true, vacation);
        assertThat(one(restOnLeave).status()).isEqualTo(DtrStatus.REST_DAY);
    }

    @Test
    void totalsSplitPaidAndUnpaidLeave() {
        List<DayPlan> plans = List.of(
                new DayPlan(MON, DAY, "S", false, null, null, true, new LeaveDay("VL", BigDecimal.ONE, true)),
                new DayPlan(MON.plusDays(1), DAY, "S", false, null, null, true,
                        new LeaveDay("LWOP", BigDecimal.ONE, false)),
                new DayPlan(MON.plusDays(2), DAY, "S", false, null, null, true,
                        new LeaveDay("SL", new BigDecimal("0.5"), true)),
                work(MON.plusDays(3), DAY));
        DtrTotals totals = DtrCalculator.totals(DtrCalculator.compute(plans, List.of(), MANILA, LATER));
        assertThat(totals.paidLeaveDays()).isEqualByComparingTo("1.5");
        assertThat(totals.unpaidLeaveDays()).isEqualByComparingTo("1");
        assertThat(totals.daysAbsent()).isEqualTo(1);
    }
}
