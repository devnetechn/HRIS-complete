package com.company.hris.payroll;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.attendance.DtrStatus;
import com.company.hris.contracts.attendance.HolidayType;
import com.company.hris.contracts.employee.RateType;
import com.company.hris.contracts.payroll.ContributionBracket;
import com.company.hris.contracts.payroll.ContributionPortion;
import com.company.hris.contracts.payroll.ContributionType;
import com.company.hris.contracts.payroll.PayFrequency;
import com.company.hris.contracts.payroll.PayItemKind;
import com.company.hris.contracts.payroll.PayLineCategory;
import com.company.hris.contracts.payroll.TaxBracket;
import com.company.hris.payroll.domain.ContributionSchedule;
import com.company.hris.payroll.domain.PayCalculator;
import com.company.hris.payroll.domain.PayInput;
import com.company.hris.payroll.domain.PayLine;
import com.company.hris.payroll.domain.PayResult;
import com.company.hris.payroll.domain.PayRules;
import com.company.hris.payroll.domain.TaxSchedule;

class PayCalculatorTest {

    static final PayRules RULES = new PayRules(261, d("8"), d("1.30"), d("1.30"), d("1.50"), d("2.00"), d("2.60"),
            d("1.25"), d("1.30"), d("0.10"));
    /** 26,100 a month at 261 days: 1,200 a day, 150 an hour, 2.50 a minute. */
    static final BigDecimal MONTHLY = d("26100");
    static final TaxSchedule NO_TAX = new TaxSchedule(List.of(new TaxBracket(d("0"), null, d("0"), d("0"), d("0"))));
    static final LocalDate START = LocalDate.of(2025, 3, 1);

    // ------------------------------------------------------------------ monthly-rated

    @Test
    void monthlyRatedGetsTheShareLessAbsencesAndLateness() {
        List<DtrDayResponse> days = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            days.add(present(i, 0, 0));
        }
        days.add(present(10, 20, 10));
        days.add(day(11, DtrStatus.ABSENT));
        days.add(day(12, DtrStatus.REST_DAY));

        PayResult r = compute(RateType.MONTHLY, MONTHLY, days, List.of(), List.of());

        assertThat(line(r, "BASIC").amount()).isEqualByComparingTo("13050.00");
        assertThat(line(r, "ABSENCES").amount()).isEqualByComparingTo("-1200.00");
        assertThat(line(r, "LATE_UNDERTIME").amount()).isEqualByComparingTo("-75.00");
        assertThat(line(r, "LATE_UNDERTIME").quantity()).isEqualByComparingTo("0.50");
        assertThat(r.grossPay()).isEqualByComparingTo("11775.00");
        assertThat(r.netPay()).isEqualByComparingTo("11775.00");
        assertThat(r.dailyRate()).isEqualByComparingTo("1200");
        assertThat(r.daysWorked()).isEqualByComparingTo("11");
        assertThat(r.daysAbsent()).isEqualByComparingTo("1");
        assertThat(r.lateUndertimeMinutes()).isEqualTo(30);
        assertThat(r.warnings()).isEmpty();
    }

    @Test
    void monthlyRatedHolidayWorkOnAWorkDayEarnsOnlyThePremium() {
        DtrDayResponse regularHoliday = worked(0, DtrStatus.HOLIDAY_WORKED, false, HolidayType.REGULAR, 480);
        DtrDayResponse regularOnRestDay = worked(1, DtrStatus.HOLIDAY_WORKED, true, HolidayType.REGULAR, 480);
        DtrDayResponse restDay = worked(2, DtrStatus.REST_DAY_WORKED, true, null, 240);
        DtrDayResponse holidayOff = holiday(3, HolidayType.REGULAR);

        PayResult r = compute(RateType.MONTHLY, MONTHLY, List.of(regularHoliday, regularOnRestDay, restDay, holidayOff),
                List.of(), List.of());

        // 480 x 2.50 x (2.00 - 1) + 480 x 2.50 x 2.60
        assertThat(line(r, "HOLIDAY_WORK").amount()).isEqualByComparingTo("4320.00");
        assertThat(line(r, "HOLIDAY_WORK").label()).isEqualTo("Holiday work premium");
        assertThat(line(r, "REST_DAY_WORK").amount()).isEqualByComparingTo("780.00");
        assertThat(find(r, "HOLIDAY_PAY")).isNull();
        assertThat(r.grossPay()).isEqualByComparingTo("18150.00");
    }

    @Test
    void halfDayLeaveExcusesUndertimeAndUnpaidLeaveIsDeductedAsSuch() {
        DtrDayResponse paidHalf = withLeave(present(0, 0, 240), "VL", "0.5", true);
        DtrDayResponse unpaidHalf = withLeave(present(1, 0, 300), "LWOP", "0.5", false);
        DtrDayResponse unpaidFull = withLeave(day(2, DtrStatus.ON_LEAVE), "LWOP", "1.0", false);
        DtrDayResponse absentHalfPaid = withLeave(day(3, DtrStatus.ABSENT), "VL", "0.5", true);

        PayResult r = compute(RateType.MONTHLY, MONTHLY, List.of(paidHalf, unpaidHalf, unpaidFull, absentHalfPaid),
                List.of(), List.of());

        // unpaid: 1 day (1,200) + 240 excused minutes (600); late: the 60 minutes beyond the half day
        assertThat(line(r, "UNPAID_LEAVE").amount()).isEqualByComparingTo("-1800.00");
        assertThat(line(r, "UNPAID_LEAVE").quantity()).isEqualByComparingTo("1.50");
        assertThat(line(r, "LATE_UNDERTIME").amount()).isEqualByComparingTo("-150.00");
        assertThat(line(r, "ABSENCES").amount()).isEqualByComparingTo("-600.00");
        assertThat(r.paidLeaveDays()).isEqualByComparingTo("1.0");
        assertThat(r.unpaidLeaveDays()).isEqualByComparingTo("1.5");
    }

    @Test
    void deductionsNeverExceedTheMonthlyShare() {
        List<DtrDayResponse> days = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            days.add(day(i, DtrStatus.ABSENT));
        }
        PayResult r = compute(RateType.MONTHLY, MONTHLY, days, List.of(), List.of());

        assertThat(r.grossPay()).isEqualByComparingTo("0.00");
        assertThat(line(r, "ABSENCES").amount()).isEqualByComparingTo("-13050.00");
        assertThat(r.warnings()).anyMatch(w -> w.contains("limited"));
    }

    @Test
    void monthlyRatedHiredMidPeriodIsPaidByTheDay() {
        List<DtrDayResponse> days = new ArrayList<>(List.of(day(0, DtrStatus.NOT_EMPLOYED), day(1, DtrStatus.NOT_EMPLOYED)));
        days.add(present(2, 0, 0));
        days.add(present(3, 0, 0));
        days.add(holiday(4, HolidayType.REGULAR));

        PayResult r = compute(RateType.MONTHLY, MONTHLY, days, List.of(), List.of());

        assertThat(line(r, "BASIC").amount()).isEqualByComparingTo("2400.00");
        assertThat(line(r, "BASIC").quantity()).isEqualByComparingTo("2");
        assertThat(line(r, "HOLIDAY_PAY").amount()).isEqualByComparingTo("1200.00");
        assertThat(r.warnings()).anyMatch(w -> w.startsWith("Not employed for the whole period"));
    }

    // ------------------------------------------------------------------ daily-rated

    @Test
    void dailyRatedIsPaidPerDayWithRegularHolidaysAndPaidLeave() {
        List<DtrDayResponse> days = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            days.add(present(i, 0, 0));
        }
        days.add(holiday(5, HolidayType.REGULAR));
        days.add(holiday(6, HolidayType.SPECIAL_NON_WORKING));
        days.add(withLeave(day(7, DtrStatus.ON_LEAVE), "SL", "1.0", true));
        days.add(worked(8, DtrStatus.REST_DAY_WORKED, true, null, 480));
        days.add(day(9, DtrStatus.ABSENT));

        PayResult r = compute(RateType.DAILY, d("600"), days, List.of(), List.of());

        assertThat(line(r, "BASIC").amount()).isEqualByComparingTo("3000.00");
        assertThat(line(r, "HOLIDAY_PAY").amount()).isEqualByComparingTo("600.00");
        assertThat(line(r, "PAID_LEAVE").amount()).isEqualByComparingTo("600.00");
        assertThat(line(r, "REST_DAY_WORK").amount()).isEqualByComparingTo("780.00");
        assertThat(find(r, "ABSENCES")).isNull();
        assertThat(r.grossPay()).isEqualByComparingTo("4980.00");
        assertThat(r.monthlyBasis()).isEqualByComparingTo("13050.00");
    }

    @Test
    void hourlyRateTimesHoursPerDayIsTheDailyRate() {
        PayResult r = compute(RateType.HOURLY, d("75"), List.of(present(0, 0, 0), present(1, 0, 60)), List.of(),
                List.of());
        assertThat(line(r, "BASIC").amount()).isEqualByComparingTo("1200.00");
        assertThat(line(r, "LATE_UNDERTIME").amount()).isEqualByComparingTo("-75.00");
    }

    // ------------------------------------------------------------------ overtime and night differential

    @Test
    void onlyApprovedOvertimeIsPaidWithTheDayPremium() {
        DtrDayResponse ordinary = overtime(present(0, 0, 0), 120, 0, 60);
        DtrDayResponse restDay = overtime(worked(1, DtrStatus.REST_DAY_WORKED, true, null, 480), 60, 0, 60);

        PayResult r = compute(RateType.MONTHLY, MONTHLY, List.of(ordinary, restDay), List.of(), List.of());

        // 60 x 2.50 x 1.25 + 60 x 2.50 x 1.30 x 1.30
        assertThat(line(r, "OVERTIME").amount()).isEqualByComparingTo("441.00");
        assertThat(line(r, "OVERTIME").quantity()).isEqualByComparingTo("2.00");
        assertThat(r.overtimeMinutes()).isEqualTo(120);
        assertThat(r.warnings()).contains("60 minutes of overtime are not approved and not paid.");
    }

    @Test
    void nightDifferentialCoversNightHoursAndTheApprovedShareOfNightOvertime() {
        DtrDayResponse night = overtime(nightShift(present(0, 0, 0), 120), 120, 60, 60);

        PayResult r = compute(RateType.MONTHLY, MONTHLY, List.of(night), List.of(), List.of());

        // 120 x 2.50 x 0.10 + 30 x 2.50 x 1.25 x 0.10 = 30 + 9.375
        assertThat(line(r, "NIGHT_DIFF").amount()).isEqualByComparingTo("39.38");
        assertThat(line(r, "NIGHT_DIFF").quantity()).isEqualByComparingTo("2.50");
    }

    // ------------------------------------------------------------------ contributions, tax, deductions

    @Test
    void halfContributionsAndSemiMonthlyTax() {
        PayResult r = computeWith(ContributionPortion.HALF, Map.of(), d("30000"), List.of(), List.of());

        assertThat(line(r, "SSS_EE").amount()).isEqualByComparingTo("750.00");
        assertThat(line(r, "SSS_ER").amount()).isEqualByComparingTo("1500.00");
        assertThat(line(r, "SSS_EC").amount()).isEqualByComparingTo("15.00");
        assertThat(line(r, "PHILHEALTH_EE").amount()).isEqualByComparingTo("375.00");
        assertThat(line(r, "PAGIBIG_EE").amount()).isEqualByComparingTo("100.00");
        assertThat(r.employeeContributions()).isEqualByComparingTo("1225.00");
        assertThat(r.employerContributions()).isEqualByComparingTo("1990.00");
        assertThat(r.taxableIncome()).isEqualByComparingTo("13775.00");
        // (13,775 - 10,417) x 15%
        assertThat(r.withholdingTax()).isEqualByComparingTo("503.70");
        assertThat(r.netPay()).isEqualByComparingTo("13271.30");
    }

    @Test
    void remainderDeductsWhatTheMonthStillLacks() {
        PayResult r = computeWith(ContributionPortion.REMAINDER, Map.of("SSS_EE", d("750"), "PHILHEALTH_EE", d("750")),
                d("30000"), List.of(), List.of());

        assertThat(line(r, "SSS_EE").amount()).isEqualByComparingTo("750.00");
        assertThat(find(r, "PHILHEALTH_EE")).isNull();
        assertThat(line(r, "PAGIBIG_EE").amount()).isEqualByComparingTo("200.00");
        assertThat(line(r, "SSS_ER").amount()).isEqualByComparingTo("3000.00");
    }

    @Test
    void nonTaxableAllowancesAndLoansAndNegativeNet() {
        UUID loan = UUID.randomUUID();
        List<PayInput.Item> items = List.of(
                new PayInput.Item(PayItemKind.EARNING, "ALLOWANCE", "Rice allowance", d("1000"), false),
                new PayInput.Item(PayItemKind.EARNING, "ADJUSTMENT", "Bonus", d("2000"), true),
                new PayInput.Item(PayItemKind.DEDUCTION, "DEDUCTION", "Uniform", d("50000"), false));
        List<PayInput.LoanDue> loans = List.of(new PayInput.LoanDue(loan, "SSS salary loan", d("1000"), d("400")));

        PayResult r = computeWith(ContributionPortion.NONE, Map.of(), d("30000"), items, loans);

        assertThat(r.grossPay()).isEqualByComparingTo("18000.00");
        assertThat(r.taxableIncome()).isEqualByComparingTo("17000.00");
        // 937.50 + (17,000 - 16,667) x 20%
        assertThat(r.withholdingTax()).isEqualByComparingTo("1004.10");
        PayLine loanLine = line(r, "LOAN");
        assertThat(loanLine.amount()).isEqualByComparingTo("400.00");
        assertThat(loanLine.loanId()).isEqualTo(loan);
        assertThat(r.otherDeductions()).isEqualByComparingTo("50400.00");
        assertThat(r.netPay()).isNegative();
        assertThat(r.warnings()).anyMatch(w -> w.startsWith("Net pay is negative"));
    }

    @Test
    void noEarningsMeansNoContributions() {
        PayResult r = compute(RateType.DAILY, d("600"), List.of(day(0, DtrStatus.ABSENT)), List.of(), List.of(),
                ContributionPortion.HALF, Map.of());
        assertThat(r.employeeContributions()).isEqualByComparingTo("0");
        assertThat(r.warnings()).anyMatch(w -> w.contains("contributions were not deducted"));
    }

    @Test
    void dayWarningsNameTheDates() {
        PayResult r = compute(RateType.MONTHLY, MONTHLY, List.of(day(0, DtrStatus.INCOMPLETE),
                day(1, DtrStatus.NO_SCHEDULE), day(2, DtrStatus.PENDING)), List.of(), List.of());
        assertThat(r.warnings()).contains("1 day with one punch only, counted as absent: Mar 1.",
                "1 day without a schedule: Mar 2.", "1 day not over yet, not counted: Mar 3.");
        assertThat(line(r, "ABSENCES").amount()).isEqualByComparingTo("-1200.00");
    }

    // ------------------------------------------------------------------ tables

    @Test
    void bracketsMustRunFromZeroWithoutGaps() {
        assertThatThrownBy(() -> new TaxSchedule(List.of(tax("1", null)))).hasMessageContaining("start at 0");
        assertThatThrownBy(() -> new TaxSchedule(List.of(tax("0", "100")))).hasMessageContaining("no upper limit");
        assertThatThrownBy(() -> new TaxSchedule(List.of(tax("0", "100"), tax("100.02", null))))
                .hasMessageContaining("must start at 100.01");
        assertThatThrownBy(() -> new TaxSchedule(List.of(tax("0", null), tax("100.01", null))))
                .hasMessageContaining("needs an upper limit");
    }

    @Test
    void contributionBaseIsLimitedToTheFloorAndCeiling() {
        ContributionSchedule philhealth = philhealth();
        assertThat(philhealth.monthly(d("8000")).employee()).isEqualByComparingTo("250.00");
        assertThat(philhealth.monthly(d("45000")).employee()).isEqualByComparingTo("1125.00");
        assertThat(philhealth.monthly(d("150000")).employer()).isEqualByComparingTo("2500.00");
    }

    // ------------------------------------------------------------------ helpers

    private static PayResult computeWith(ContributionPortion portion, Map<String, BigDecimal> already,
                                         BigDecimal monthly, List<PayInput.Item> items,
                                         List<PayInput.LoanDue> loans) {
        List<DtrDayResponse> days = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            days.add(present(i, 0, 0));
        }
        return compute(RateType.MONTHLY, monthly, days, items, loans, portion, already);
    }

    private static PayResult compute(RateType type, BigDecimal rate, List<DtrDayResponse> days,
                                     List<PayInput.Item> items, List<PayInput.LoanDue> loans) {
        return compute(type, rate, days, items, loans, ContributionPortion.NONE, Map.of());
    }

    private static PayResult compute(RateType type, BigDecimal rate, List<DtrDayResponse> days,
                                     List<PayInput.Item> items, List<PayInput.LoanDue> loans,
                                     ContributionPortion portion, Map<String, BigDecimal> already) {
        Map<ContributionType, ContributionSchedule> tables = Map.of(ContributionType.SSS, sss(),
                ContributionType.PHILHEALTH, philhealth(), ContributionType.PAGIBIG, pagibig());
        TaxSchedule tax = portion == ContributionPortion.NONE && items.isEmpty() ? NO_TAX : semiMonthlyTax();
        return PayCalculator.compute(new PayInput(RULES, PayFrequency.SEMI_MONTHLY, portion, type, rate, days, items,
                loans, tables, tax, already));
    }

    static ContributionSchedule sss() {
        return new ContributionSchedule(List.of(
                bracket("0", "29749.99", "100", "200", "10", "0", "0", null, null),
                bracket("29750", "30249.99", "1500", "3000", "30", "0", "0", null, null),
                bracket("30250", null, "1750", "3500", "30", "0", "0", null, null)));
    }

    static ContributionSchedule philhealth() {
        return new ContributionSchedule(List.of(
                bracket("0", null, "0", "0", "0", "0.025", "0.025", "10000", "100000")));
    }

    static ContributionSchedule pagibig() {
        return new ContributionSchedule(List.of(
                bracket("0", "1500", "0", "0", "0", "0.01", "0.02", null, null),
                bracket("1500.01", null, "0", "0", "0", "0.02", "0.02", null, "10000")));
    }

    static TaxSchedule semiMonthlyTax() {
        return new TaxSchedule(List.of(
                new TaxBracket(d("0"), d("10417"), d("0"), d("0"), d("0")),
                new TaxBracket(d("10417.01"), d("16666.99"), d("0"), d("0.15"), d("10417")),
                new TaxBracket(d("16667"), d("33332.99"), d("937.50"), d("0.20"), d("16667")),
                new TaxBracket(d("33333"), null, d("4270.70"), d("0.25"), d("33333"))));
    }

    private static ContributionBracket bracket(String lower, String upper, String ee, String er, String ec,
                                               String eeRate, String erRate, String floor, String ceiling) {
        return new ContributionBracket(d(lower), upper == null ? null : d(upper), d(ee), d(er), d(ec), d(eeRate),
                d(erRate), floor == null ? null : d(floor), ceiling == null ? null : d(ceiling));
    }

    private static TaxBracket tax(String lower, String upper) {
        return new TaxBracket(d(lower), upper == null ? null : d(upper), d("0"), d("0"), d("0"));
    }

    private static PayLine line(PayResult r, String code) {
        PayLine line = find(r, code);
        assertThat(line).as("line " + code + " in " + r.lines()).isNotNull();
        return line;
    }

    private static PayLine find(PayResult r, String code) {
        return r.lines().stream().filter(l -> l.code().equals(code)).findFirst().orElse(null);
    }

    static DtrDayResponse day(int offset, DtrStatus status) {
        return new DtrDayResponse(START.plusDays(offset), status, status == DtrStatus.REST_DAY, null, null, "DAY",
                null, null, null, null, 0, 0, 0, 0, 0, 0, 0, null, null, false, 0);
    }

    static DtrDayResponse present(int offset, int late, int undertime) {
        return new DtrDayResponse(START.plusDays(offset), DtrStatus.PRESENT, false, null, null, "DAY", null, null,
                null, null, 2, 480 - late - undertime, late, undertime, 0, 0, 0, null, null, false, 0);
    }

    static DtrDayResponse worked(int offset, DtrStatus status, boolean restDay, HolidayType holiday, int minutes) {
        return new DtrDayResponse(START.plusDays(offset), status, restDay, holiday, holiday == null ? null : "Holiday",
                "DAY", null, null, null, null, 2, minutes, 0, 0, 0, 0, 0, null, null, false, 0);
    }

    static DtrDayResponse holiday(int offset, HolidayType type) {
        return new DtrDayResponse(START.plusDays(offset), DtrStatus.HOLIDAY, false, type, "Holiday", "DAY", null, null,
                null, null, 0, 0, 0, 0, 0, 0, 0, null, null, false, 0);
    }

    static DtrDayResponse withLeave(DtrDayResponse d, String code, String days, boolean paid) {
        return new DtrDayResponse(d.date(), d.status(), d.restDay(), d.holidayType(), d.holidayName(), d.shiftCode(),
                null, null, null, null, d.punchCount(), d.regularMinutes(), d.lateMinutes(), d.undertimeMinutes(),
                d.overtimeMinutes(), d.nightRegularMinutes(), d.nightOvertimeMinutes(), code, d(days), paid,
                d.approvedOvertimeMinutes());
    }

    static DtrDayResponse overtime(DtrDayResponse d, int overtime, int nightOvertime, int approved) {
        return new DtrDayResponse(d.date(), d.status(), d.restDay(), d.holidayType(), d.holidayName(), d.shiftCode(),
                null, null, null, null, d.punchCount(), d.regularMinutes(), d.lateMinutes(), d.undertimeMinutes(),
                overtime, d.nightRegularMinutes(), nightOvertime, d.leaveCode(), d.leaveDays(), d.leavePaid(),
                approved);
    }

    static DtrDayResponse nightShift(DtrDayResponse d, int nightRegular) {
        return new DtrDayResponse(d.date(), d.status(), d.restDay(), d.holidayType(), d.holidayName(), d.shiftCode(),
                null, null, null, null, d.punchCount(), d.regularMinutes(), d.lateMinutes(), d.undertimeMinutes(),
                d.overtimeMinutes(), nightRegular, d.nightOvertimeMinutes(), d.leaveCode(), d.leaveDays(),
                d.leavePaid(), d.approvedOvertimeMinutes());
    }

    static BigDecimal d(String value) {
        return new BigDecimal(value);
    }
}
