package com.company.hris.payroll.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.attendance.DtrStatus;
import com.company.hris.contracts.attendance.HolidayType;
import com.company.hris.contracts.employee.RateType;
import com.company.hris.contracts.payroll.ContributionPortion;
import com.company.hris.contracts.payroll.ContributionType;
import com.company.hris.contracts.payroll.PayItemKind;
import com.company.hris.contracts.payroll.PayLineCategory;

/**
 * Computes one employee's pay for one payroll period from the daily time record. Plain Java with no
 * Spring or database, so every rule is covered by unit tests. All money is {@link BigDecimal}; each
 * line is rounded half-up to centavos once, after its days are added up.
 *
 * <h2>Rates</h2>
 * <ul>
 *   <li>Daily rate D: monthly x 12 / work days per year; the daily amount; or hourly x hours per day.
 *       Hourly rate H = D / hours per day.</li>
 *   <li>The monthly basis for contributions is the monthly rate, or D x work days per year / 12.</li>
 * </ul>
 *
 * <h2>Monthly-rated employees employed for the whole period</h2>
 * <ul>
 *   <li>Basic pay is the period's share of the monthly rate (half, all, or 12/52 for weekly) and covers
 *       work days and holidays that are not worked.</li>
 *   <li>Absences (no punches, or one punch only) are deducted at D a day, late and undertime minutes at
 *       H / 60 a minute, and leave without pay at D a day. These deductions never exceed the basic pay.</li>
 * </ul>
 *
 * <h2>Daily- and hourly-rated employees, and monthly-rated employees hired or separated in the period</h2>
 * <ul>
 *   <li>Paid D for each work day worked, less late and undertime; D for each paid leave day; and D for
 *       each regular holiday not worked that is not a rest day. Special days not worked are unpaid.</li>
 * </ul>
 *
 * <h2>For everyone</h2>
 * <ul>
 *   <li>A half-day leave excuses up to half a day of late, undertime or absence; leave without pay is
 *       deducted as such instead.</li>
 *   <li>Work on a rest day or a holiday is paid at H x the day's multiplier. Monthly-rated employees,
 *       whose basic pay already covers a holiday on a work day, get only the premium (multiplier - 1)
 *       for it.</li>
 *   <li>Only approved overtime is paid: H x the overtime rate on ordinary days, H x the day's multiplier
 *       x the overtime premium rate on rest days and holidays.</li>
 *   <li>Night differential: the night shift rate x the pay for each minute between 22:00 and 06:00. Night
 *       overtime counts in the same share as the approved part of the day's overtime.</li>
 *   <li>Contributions use the monthly basis and the effective tables. HALF deducts half the month's
 *       amount; REMAINDER deducts what the month still lacks after finalized payrolls of the same month.
 *       Nothing is deducted when the period has no earnings.</li>
 *   <li>Taxable income = taxable earnings - employee contributions. Tax comes from the frequency's
 *       table.</li>
 *   <li>Loans deduct the amortization, or the balance when smaller.</li>
 * </ul>
 */
public final class PayCalculator {

    private static final BigDecimal SIXTY = BigDecimal.valueOf(60);
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    private PayCalculator() {
    }

    public static BigDecimal dailyRate(RateType type, BigDecimal amount, PayRules rules) {
        return switch (type) {
            case MONTHLY -> Money.divide(amount.multiply(TWELVE), BigDecimal.valueOf(rules.workDaysPerYear()));
            case DAILY -> amount;
            case HOURLY -> amount.multiply(rules.hoursPerDay());
        };
    }

    public static BigDecimal monthlyBasis(RateType type, BigDecimal amount, PayRules rules) {
        return type == RateType.MONTHLY ? Money.round(amount)
                : Money.round(Money.divide(dailyRate(type, amount, rules)
                .multiply(BigDecimal.valueOf(rules.workDaysPerYear())), TWELVE));
    }

    public static PayResult compute(PayInput in) {
        return new Run(in).compute();
    }

    private static final class Run {

        private final PayInput in;
        private final PayRules rules;
        private final BigDecimal daily;
        private final BigDecimal perMinute;
        private final int dayMinutes;
        private final boolean monthlyMode;
        private final List<String> warnings = new ArrayList<>();
        private final List<PayLine> lines = new ArrayList<>();

        private BigDecimal basicDays = BigDecimal.ZERO;
        private BigDecimal holidayDays = BigDecimal.ZERO;
        private BigDecimal paidLeavePayDays = BigDecimal.ZERO;
        private BigDecimal absenceDays = BigDecimal.ZERO;
        private BigDecimal unpaidLeaveDeductDays = BigDecimal.ZERO;
        private int unpaidLeaveMinutes;
        private int lateUndertimeMinutes;
        private int restDayMinutes;
        private BigDecimal restDayAmount = BigDecimal.ZERO;
        private int holidayWorkMinutes;
        private BigDecimal holidayWorkAmount = BigDecimal.ZERO;
        private int overtimeMinutes;
        private BigDecimal overtimeAmount = BigDecimal.ZERO;
        private int nightMinutes;
        private BigDecimal nightAmount = BigDecimal.ZERO;
        private int daysWorked;
        private int unapprovedOvertime;
        private BigDecimal paidLeaveDays = BigDecimal.ZERO;
        private BigDecimal unpaidLeaveDays = BigDecimal.ZERO;
        private final List<LocalDate> incomplete = new ArrayList<>();
        private final List<LocalDate> noSchedule = new ArrayList<>();
        private final List<LocalDate> pending = new ArrayList<>();

        Run(PayInput in) {
            this.in = in;
            this.rules = in.rules();
            this.daily = dailyRate(in.rateType(), in.rateAmount(), rules);
            this.perMinute = Money.divide(daily, rules.hoursPerDay().multiply(SIXTY));
            this.dayMinutes = rules.hoursPerDay().multiply(SIXTY).setScale(0, RoundingMode.HALF_UP).intValueExact();
            boolean wholePeriod = in.days().stream().noneMatch(d -> d.status() == DtrStatus.NOT_EMPLOYED);
            this.monthlyMode = in.rateType() == RateType.MONTHLY && wholePeriod;
            if (in.rateType() == RateType.MONTHLY && !wholePeriod) {
                warnings.add("Not employed for the whole period: paid by the day worked instead of the monthly share.");
            }
        }

        PayResult compute() {
            in.days().forEach(this::day);
            timeLines();
            for (PayInput.Item item : in.items()) {
                if (item.kind() == PayItemKind.EARNING) {
                    lines.add(PayLine.of(PayLineCategory.EARNING, item.code(), item.label(),
                            Money.round(item.amount()), item.taxable()));
                }
            }
            BigDecimal gross = sum(PayLineCategory.EARNING, false);
            BigDecimal taxableEarnings = sum(PayLineCategory.EARNING, true);

            contributions(gross);
            BigDecimal employee = sum(PayLineCategory.CONTRIBUTION, false);
            BigDecimal employer = sum(PayLineCategory.EMPLOYER, false);

            BigDecimal taxable = taxableEarnings.subtract(employee).max(BigDecimal.ZERO);
            BigDecimal tax = in.tax().tax(taxable);
            if (tax.signum() > 0) {
                lines.add(PayLine.of(PayLineCategory.TAX, "WTAX", "Withholding tax", tax, false));
            }

            for (PayInput.LoanDue loan : in.loans()) {
                BigDecimal amount = Money.round(loan.amortization().min(loan.balance()));
                if (amount.signum() > 0) {
                    lines.add(new PayLine(PayLineCategory.DEDUCTION, "LOAN", loan.label(), null, null, amount, false,
                            loan.loanId()));
                }
            }
            for (PayInput.Item item : in.items()) {
                if (item.kind() == PayItemKind.DEDUCTION) {
                    lines.add(PayLine.of(PayLineCategory.DEDUCTION, item.code(), item.label(),
                            Money.round(item.amount()), false));
                }
            }
            BigDecimal other = sum(PayLineCategory.DEDUCTION, false);
            BigDecimal net = gross.subtract(employee).subtract(tax).subtract(other);

            dayWarnings();
            if (net.signum() < 0) {
                warnings.add("Net pay is negative: reduce or stop deductions before submitting.");
            }
            return new PayResult(daily.setScale(6, RoundingMode.HALF_UP), monthlyBasis(in.rateType(),
                    in.rateAmount(), rules), BigDecimal.valueOf(daysWorked).setScale(1),
                    absenceDays.setScale(1, RoundingMode.HALF_UP), lateUndertimeMinutes, overtimeMinutes,
                    paidLeaveDays.setScale(1, RoundingMode.HALF_UP), unpaidLeaveDays.setScale(1, RoundingMode.HALF_UP),
                    List.copyOf(lines), gross, Money.round(taxable), employee, employer, tax, other, net,
                    List.copyOf(warnings));
        }

        private void day(DtrDayResponse d) {
            BigDecimal leave = d.leaveDays() == null ? BigDecimal.ZERO : d.leaveDays().min(BigDecimal.ONE);
            if (leave.signum() > 0 && d.status() != DtrStatus.NOT_EMPLOYED) {
                if (d.leavePaid()) {
                    paidLeaveDays = paidLeaveDays.add(leave);
                } else {
                    unpaidLeaveDays = unpaidLeaveDays.add(leave);
                }
            }
            BigDecimal multiplier = multiplier(d.restDay(), d.holidayType());
            switch (d.status()) {
                case NOT_EMPLOYED -> {
                }
                case PENDING -> pending.add(d.date());
                case NO_SCHEDULE -> noSchedule.add(d.date());
                case REST_DAY -> {
                    if (!monthlyMode && d.leavePaid()) {
                        paidLeavePayDays = paidLeavePayDays.add(leave);
                    }
                }
                case HOLIDAY -> {
                    if (!monthlyMode) {
                        if (d.holidayType() == HolidayType.REGULAR && !d.restDay()) {
                            holidayDays = holidayDays.add(BigDecimal.ONE);
                        } else if (d.leavePaid()) {
                            paidLeavePayDays = paidLeavePayDays.add(leave);
                        }
                    }
                }
                case ON_LEAVE -> missedDay(BigDecimal.ONE, d.leavePaid());
                case ABSENT, INCOMPLETE -> {
                    if (d.status() == DtrStatus.INCOMPLETE) {
                        incomplete.add(d.date());
                    }
                    absenceDays = absenceDays.add(BigDecimal.ONE.subtract(leave));
                    missedDay(leave, d.leavePaid());
                }
                case PRESENT -> {
                    daysWorked++;
                    if (!monthlyMode) {
                        basicDays = basicDays.add(BigDecimal.ONE);
                    }
                    int missed = d.lateMinutes() + d.undertimeMinutes();
                    int excused = Math.min(missed, leave.multiply(BigDecimal.valueOf(dayMinutes)).intValue());
                    lateUndertimeMinutes += missed - excused;
                    if (!d.leavePaid()) {
                        unpaidLeaveMinutes += excused;
                    }
                }
                case REST_DAY_WORKED, HOLIDAY_WORKED -> {
                    daysWorked++;
                    boolean premiumOnly = monthlyMode && !d.restDay();
                    BigDecimal factor = premiumOnly ? multiplier.subtract(BigDecimal.ONE) : multiplier;
                    BigDecimal amount = perMinute.multiply(BigDecimal.valueOf(d.regularMinutes())).multiply(factor);
                    if (d.status() == DtrStatus.REST_DAY_WORKED) {
                        restDayMinutes += d.regularMinutes();
                        restDayAmount = restDayAmount.add(amount);
                    } else {
                        holidayWorkMinutes += d.regularMinutes();
                        holidayWorkAmount = holidayWorkAmount.add(amount);
                    }
                }
            }
            overtimeAndNight(d, multiplier);
        }

        /** A work day not worked, {@code covered} of it by leave. Absence beyond the leave is counted by the caller. */
        private void missedDay(BigDecimal covered, boolean paid) {
            if (covered.signum() == 0) {
                return;
            }
            if (paid) {
                if (!monthlyMode) {
                    paidLeavePayDays = paidLeavePayDays.add(covered);
                }
            } else if (monthlyMode) {
                unpaidLeaveDeductDays = unpaidLeaveDeductDays.add(covered);
            }
        }

        private void overtimeAndNight(DtrDayResponse d, BigDecimal multiplier) {
            boolean ordinary = multiplier.compareTo(BigDecimal.ONE) == 0;
            BigDecimal overtimeFactor = ordinary ? rules.overtimeRate()
                    : multiplier.multiply(rules.overtimePremiumRate());
            int approved = Math.min(d.approvedOvertimeMinutes(), d.overtimeMinutes());
            unapprovedOvertime += d.overtimeMinutes() - approved;
            if (approved > 0) {
                overtimeMinutes += approved;
                overtimeAmount = overtimeAmount.add(perMinute.multiply(BigDecimal.valueOf(approved))
                        .multiply(overtimeFactor));
            }
            int nightOvertime = d.overtimeMinutes() == 0 ? 0
                    : (int) ((long) d.nightOvertimeMinutes() * approved / d.overtimeMinutes());
            if (d.nightRegularMinutes() > 0 || nightOvertime > 0) {
                nightMinutes += d.nightRegularMinutes() + nightOvertime;
                BigDecimal regular = perMinute.multiply(BigDecimal.valueOf(d.nightRegularMinutes())).multiply(multiplier);
                BigDecimal overtime = perMinute.multiply(BigDecimal.valueOf(nightOvertime)).multiply(overtimeFactor);
                nightAmount = nightAmount.add(regular.add(overtime).multiply(rules.nightDifferentialRate()));
            }
        }

        private BigDecimal multiplier(boolean restDay, HolidayType holiday) {
            if (holiday == HolidayType.REGULAR) {
                return restDay ? rules.regularHolidayRestRate() : rules.regularHolidayRate();
            }
            if (holiday == HolidayType.SPECIAL_NON_WORKING) {
                return restDay ? rules.specialHolidayRestRate() : rules.specialHolidayRate();
            }
            return restDay ? rules.restDayRate() : BigDecimal.ONE;
        }

        private void timeLines() {
            BigDecimal late = Money.round(perMinute.multiply(BigDecimal.valueOf(lateUndertimeMinutes))).negate();
            BigDecimal unpaidMinutesAmount = perMinute.multiply(BigDecimal.valueOf(unpaidLeaveMinutes));
            BigDecimal unpaidQuantity = unpaidLeaveDeductDays.add(Money.divide(BigDecimal.valueOf(unpaidLeaveMinutes),
                    BigDecimal.valueOf(dayMinutes)));
            BigDecimal unpaid = Money.round(daily.multiply(unpaidLeaveDeductDays).add(unpaidMinutesAmount)).negate();
            if (monthlyMode) {
                BigDecimal basic = Money.round(switch (in.frequency()) {
                    case SEMI_MONTHLY -> Money.divide(in.rateAmount(), TWO);
                    case MONTHLY -> in.rateAmount();
                    case WEEKLY -> Money.divide(in.rateAmount().multiply(TWELVE), BigDecimal.valueOf(52));
                });
                BigDecimal absences = Money.round(daily.multiply(absenceDays)).negate();
                // the deductions never exceed the basic pay: reduce late, then leave without pay, then absences
                BigDecimal excess = basic.add(absences).add(unpaid).add(late).negate();
                if (excess.signum() > 0) {
                    warnings.add("Absences and other time deductions exceed the basic pay; they were limited to it.");
                    BigDecimal cut = excess.min(late.negate());
                    late = late.add(cut);
                    excess = excess.subtract(cut);
                    cut = excess.min(unpaid.negate());
                    unpaid = unpaid.add(cut);
                    excess = excess.subtract(cut);
                    absences = absences.add(excess);
                }
                lines.add(PayLine.of(PayLineCategory.EARNING, "BASIC", "Basic pay", basic, true));
                addDays("ABSENCES", "Absences", absenceDays, absences);
            } else {
                addDays("BASIC", "Basic pay", basicDays, Money.round(daily.multiply(basicDays)));
                addDays("HOLIDAY_PAY", "Regular holiday pay (not worked)", holidayDays,
                        Money.round(daily.multiply(holidayDays)));
                addDays("PAID_LEAVE", "Paid leave", paidLeavePayDays, Money.round(daily.multiply(paidLeavePayDays)));
            }
            addDays("UNPAID_LEAVE", "Leave without pay", unpaidQuantity, unpaid);
            addMinutes("LATE_UNDERTIME", "Late and undertime", lateUndertimeMinutes, late);
            addMinutes("REST_DAY_WORK", "Rest day work", restDayMinutes, Money.round(restDayAmount));
            addMinutes("HOLIDAY_WORK", monthlyMode ? "Holiday work premium" : "Holiday work", holidayWorkMinutes,
                    Money.round(holidayWorkAmount));
            addMinutes("OVERTIME", "Overtime", overtimeMinutes, Money.round(overtimeAmount));
            addMinutes("NIGHT_DIFF", "Night differential", nightMinutes, Money.round(nightAmount));
        }

        private void addDays(String code, String label, BigDecimal days, BigDecimal amount) {
            if (amount.signum() != 0) {
                lines.add(new PayLine(PayLineCategory.EARNING, code, label, days.setScale(2, RoundingMode.HALF_UP),
                        "DAYS", amount, true, null));
            }
        }

        private void addMinutes(String code, String label, int minutes, BigDecimal amount) {
            if (amount.signum() != 0) {
                lines.add(new PayLine(PayLineCategory.EARNING, code, label,
                        Money.round(Money.divide(BigDecimal.valueOf(minutes), SIXTY)), "HOURS", amount, true, null));
            }
        }

        private void contributions(BigDecimal gross) {
            if (in.portion() == ContributionPortion.NONE) {
                return;
            }
            if (gross.signum() <= 0) {
                warnings.add("No earnings in this period: contributions were not deducted.");
                return;
            }
            BigDecimal basis = monthlyBasis(in.rateType(), in.rateAmount(), rules);
            Map<ContributionType, String> labels = new EnumMap<>(ContributionType.class);
            labels.put(ContributionType.SSS, "SSS");
            labels.put(ContributionType.PHILHEALTH, "PhilHealth");
            labels.put(ContributionType.PAGIBIG, "Pag-IBIG");
            for (ContributionType type : ContributionType.values()) {
                ContributionSchedule schedule = in.contributions().get(type);
                if (schedule == null) {
                    throw new IllegalStateException("No " + type + " table");
                }
                ContributionSchedule.Monthly monthly = schedule.monthly(basis);
                String label = labels.get(type);
                add(PayLineCategory.CONTRIBUTION, type + "_EE", label, monthly.employee());
                add(PayLineCategory.EMPLOYER, type + "_ER", label + " (employer)", monthly.employer());
                add(PayLineCategory.EMPLOYER, type + "_EC", label + " EC (employer)", monthly.ec());
            }
        }

        private void add(PayLineCategory category, String code, String label, BigDecimal monthly) {
            BigDecimal remaining = monthly.subtract(in.alreadyDeducted().getOrDefault(code, BigDecimal.ZERO))
                    .max(BigDecimal.ZERO);
            BigDecimal amount = in.portion() == ContributionPortion.HALF
                    ? Money.round(Money.divide(monthly, TWO)).min(remaining)
                    : remaining;
            if (amount.signum() > 0) {
                lines.add(PayLine.of(category, code, label, Money.round(amount), false));
            }
        }

        private BigDecimal sum(PayLineCategory category, boolean taxableOnly) {
            return lines.stream()
                    .filter(l -> l.category() == category && (!taxableOnly || l.taxable()))
                    .map(PayLine::amount)
                    .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        }

        private void dayWarnings() {
            if (!incomplete.isEmpty()) {
                warnings.add(count(incomplete.size(), "day") + " with one punch only, counted as absent: "
                        + dates(incomplete) + ".");
            }
            if (!noSchedule.isEmpty()) {
                warnings.add(count(noSchedule.size(), "day") + " without a schedule"
                        + (monthlyMode ? "" : ", not paid") + ": " + dates(noSchedule) + ".");
            }
            if (!pending.isEmpty()) {
                warnings.add(count(pending.size(), "day") + " not over yet, not counted: " + dates(pending) + ".");
            }
            if (unapprovedOvertime > 0) {
                warnings.add(unapprovedOvertime + " minutes of overtime are not approved and not paid.");
            }
        }

        private static String count(int n, String noun) {
            return n + " " + noun + (n == 1 ? "" : "s");
        }

        private static String dates(List<LocalDate> dates) {
            List<String> shown = dates.stream().limit(10).map(DAY::format).toList();
            return String.join(", ", shown) + (dates.size() > 10 ? " and " + (dates.size() - 10) + " more" : "");
        }
    }
}
