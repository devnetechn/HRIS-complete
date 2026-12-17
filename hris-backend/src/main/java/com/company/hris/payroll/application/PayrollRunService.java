package com.company.hris.payroll.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.attendance.application.DtrService;
import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.ConflictException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.config.HrisProperties;
import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.attendance.DtrStatus;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.payroll.ContributionPortion;
import com.company.hris.contracts.payroll.ContributionType;
import com.company.hris.contracts.payroll.CreatePayrollRequest;
import com.company.hris.contracts.payroll.PayItemKind;
import com.company.hris.contracts.payroll.PayLineResponse;
import com.company.hris.contracts.payroll.PayrollAction;
import com.company.hris.contracts.payroll.PayrollActionRequest;
import com.company.hris.contracts.payroll.PayrollApprovalEntry;
import com.company.hris.contracts.payroll.PayrollDetailResponse;
import com.company.hris.contracts.payroll.PayrollRunResponse;
import com.company.hris.contracts.payroll.PayrollStatus;
import com.company.hris.contracts.payroll.RunItemRequest;
import com.company.hris.contracts.payroll.RunItemResponse;
import com.company.hris.employee.application.EmployeeDirectory;
import com.company.hris.employee.application.EmployeeDirectory.PayrollProfile;
import com.company.hris.employee.application.EmployeeDirectory.Rate;
import com.company.hris.payroll.domain.ContributionSchedule;
import com.company.hris.payroll.domain.PayCalculator;
import com.company.hris.payroll.domain.PayInput;
import com.company.hris.payroll.domain.PayLine;
import com.company.hris.payroll.domain.PayResult;
import com.company.hris.payroll.domain.PayRules;
import com.company.hris.payroll.domain.PayrollRun;
import com.company.hris.payroll.domain.TaxSchedule;
import com.company.hris.payroll.infrastructure.PayrollRunRepository;
import com.company.hris.payroll.infrastructure.PayrollStore;
import com.company.hris.payroll.infrastructure.PayrollStore.Detail;
import com.company.hris.payroll.infrastructure.PayrollStore.Period;
import com.company.hris.payroll.infrastructure.PayrollStore.RunItem;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

/**
 * Payroll runs: one per period, computed from the time records, then submitted, approved and finalized.
 * A finalized run never changes; corrections go into a later run as one-time items.
 */
@Service
public class PayrollRunService {

    private static final LocalDate EARLIEST = LocalDate.of(2000, 1, 1);
    private static final LocalDate LATEST = LocalDate.of(2100, 12, 31);

    private final PayrollRunRepository runs;
    private final PayrollStore store;
    private final PayrollSettingsService settings;
    private final PayrollTableService tables;
    private final EmployeePayService employeePay;
    private final EmployeeDirectory employees;
    private final DtrService dtr;
    private final UserDirectory userDirectory;
    private final AuditService audit;
    private final Clock clock;
    private final ZoneId zone;

    public PayrollRunService(PayrollRunRepository runs, PayrollStore store, PayrollSettingsService settings,
                             PayrollTableService tables, EmployeePayService employeePay, EmployeeDirectory employees,
                             DtrService dtr, UserDirectory userDirectory, AuditService audit, Clock clock,
                             HrisProperties properties) {
        this.runs = runs;
        this.store = store;
        this.settings = settings;
        this.tables = tables;
        this.employeePay = employeePay;
        this.employees = employees;
        this.dtr = dtr;
        this.userDirectory = userDirectory;
        this.audit = audit;
        this.clock = clock;
        this.zone = properties.timezone();
    }

    // ------------------------------------------------------------------ reading

    @Transactional(readOnly = true)
    public List<PayrollRunResponse> list(PayrollStatus status, LocalDate from, LocalDate to) {
        List<PayrollRun> found = runs.findAllById(store.runIds(status, from == null ? EARLIEST : from,
                to == null ? LATEST : to));
        Map<UUID, Period> periods = store.periods(found.stream().map(PayrollRun::getPeriodId).toList());
        Map<UUID, Integer> warned = store.employeesWithWarnings(found.stream().map(PayrollRun::getId).toList());
        Map<UUID, String> names = userDirectory.usernames(found.stream().flatMap(PayrollRunService::actors).toList());
        return found.stream()
                .sorted((a, b) -> periods.get(b.getPeriodId()).startDate()
                        .compareTo(periods.get(a.getPeriodId()).startDate()))
                .map(r -> toResponse(r, periods.get(r.getPeriodId()), warned.getOrDefault(r.getId(), 0), names))
                .toList();
    }

    @Transactional(readOnly = true)
    public PayrollRunResponse get(UUID runId) {
        return toResponse(find(runId));
    }

    /** The payroll register: one row per employee, without lines. */
    @Transactional(readOnly = true)
    public List<PayrollDetailResponse> details(UUID runId) {
        find(runId);
        return store.details(runId).stream().map(d -> toResponse(d, List.of())).toList();
    }

    @Transactional(readOnly = true)
    public PayrollDetailResponse detail(UUID runId, UUID detailId) {
        Detail d = store.detail(detailId).filter(x -> x.runId().equals(runId))
                .orElseThrow(() -> new NotFoundException("Payroll detail"));
        return toResponse(d, store.lines(List.of(d.id())).getOrDefault(d.id(), List.of()));
    }

    /** Details with their lines, for payslips; all employees when {@code employeeId} is null. */
    @Transactional(readOnly = true)
    public List<PayrollDetailResponse> detailsWithLines(UUID runId, UUID employeeId) {
        find(runId);
        List<Detail> details = store.details(runId).stream()
                .filter(d -> employeeId == null || d.employeeId().equals(employeeId)).toList();
        Map<UUID, List<PayLine>> lines = store.lines(details.stream().map(Detail::id).toList());
        return details.stream().map(d -> toResponse(d, lines.getOrDefault(d.id(), List.of()))).toList();
    }

    @Transactional(readOnly = true)
    public List<PayrollApprovalEntry> approvals(UUID runId) {
        find(runId);
        List<PayrollStore.Approval> trail = store.approvals(runId);
        Map<UUID, String> names = userDirectory.usernames(trail.stream().map(PayrollStore.Approval::actor).toList());
        return trail.stream().map(a -> new PayrollApprovalEntry(a.action(), a.note(), name(names, a.actor()),
                a.actedAt())).toList();
    }

    @Transactional(readOnly = true)
    public List<RunItemResponse> items(UUID runId) {
        find(runId);
        List<RunItem> items = store.runItems(runId);
        Map<UUID, String> names = userDirectory.usernames(items.stream().map(RunItem::createdBy).toList());
        return items.stream().map(i -> toResponse(i, names)).toList();
    }

    // ------------------------------------------------------------------ creating and computing

    @Transactional
    public PayrollRunResponse create(CreatePayrollRequest request) {
        validatePeriod(request);
        store.lock("periods");
        store.overlappingPeriod(request.startDate(), request.endDate()).ifPresent(p -> {
            throw new BusinessRuleException("PERIOD_OVERLAP", "These dates overlap the payroll of " + p.startDate()
                    + " to " + p.endDate() + ".");
        });
        UUID by = CurrentUser.idOrNull();
        UUID periodId = store.insertPeriod(request.frequency(), request.startDate(), request.endDate(),
                request.payDate(), request.contributionPortion(), by);
        PayrollRun run = runs.saveAndFlush(new PayrollRun(periodId, by, clock.instant()));
        store.recordAction(run.getId(), PayrollAction.CREATED, null, by);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("frequency", request.frequency().name());
        details.put("startDate", request.startDate().toString());
        details.put("endDate", request.endDate().toString());
        details.put("payDate", request.payDate().toString());
        details.put("contributionPortion", request.contributionPortion().name());
        audit.record(AuditEvent.of("PAYROLL_CREATED", AuditOutcome.SUCCESS).entity("PAYROLL_RUN", run.getId())
                .details(details));
        return toResponse(run);
    }

    @Transactional
    public PayrollRunResponse compute(UUID runId, PayrollActionRequest request) {
        PayrollRun run = lockDraft(runId, request.version());
        Period period = store.period(run.getPeriodId()).orElseThrow();
        computeAll(run, period);
        store.recordAction(runId, PayrollAction.COMPUTED, null, CurrentUser.idOrNull());
        audit.record(AuditEvent.of("PAYROLL_COMPUTED", AuditOutcome.SUCCESS).entity("PAYROLL_RUN", runId)
                .details(Map.of("employees", run.getEmployeeCount(), "totalNet", run.getTotalNet())));
        return toResponse(run);
    }

    @Transactional
    public RunItemResponse addItem(UUID runId, RunItemRequest request) {
        PayrollRun run = lockDraft(runId, null);
        if (!employees.exists(request.employeeId())) {
            throw new NotFoundException("Employee");
        }
        if (request.kind() == PayItemKind.DEDUCTION && request.taxable()) {
            throw new BusinessRuleException("INVALID_PAY_ITEM", "Only earnings can be taxable.");
        }
        UUID by = CurrentUser.idOrNull();
        UUID itemId = store.insertRunItem(runId, request.employeeId(), request.kind(), request.label().trim(),
                request.amount(), request.taxable(), request.reason().trim(), by);
        recomputeOne(run, request.employeeId());
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("employeeId", request.employeeId().toString());
        details.put("kind", request.kind().name());
        details.put("label", request.label().trim());
        details.put("amount", request.amount());
        details.put("taxable", request.taxable());
        details.put("reason", request.reason().trim());
        audit.record(AuditEvent.of("PAYROLL_ITEM_ADDED", AuditOutcome.SUCCESS).entity("PAYROLL_RUN", runId)
                .details(details));
        RunItem item = store.runItem(itemId).orElseThrow();
        return toResponse(item, userDirectory.usernames(Collections.singletonList(by)));
    }

    @Transactional
    public void removeItem(UUID runId, UUID itemId) {
        PayrollRun run = lockDraft(runId, null);
        RunItem item = store.runItem(itemId).filter(i -> i.runId().equals(runId))
                .orElseThrow(() -> new NotFoundException("Payroll item"));
        store.deleteRunItem(itemId);
        recomputeOne(run, item.employeeId());
        audit.record(AuditEvent.of("PAYROLL_ITEM_REMOVED", AuditOutcome.SUCCESS).entity("PAYROLL_RUN", runId)
                .details(Map.of("employeeId", item.employeeId().toString(), "label", item.label(),
                        "amount", item.amount())));
    }

    // ------------------------------------------------------------------ workflow

    /** Recomputes the run so the approver sees current figures, then submits it. */
    @Transactional
    public PayrollRunResponse submit(UUID runId, PayrollActionRequest request) {
        PayrollRun run = lockDraft(runId, request.version());
        Period period = store.period(run.getPeriodId()).orElseThrow();
        List<LocalDate> earlier = store.openRunsBefore(period.startDate());
        if (!earlier.isEmpty()) {
            throw new BusinessRuleException("EARLIER_PAYROLL_OPEN", "Finalize or cancel the payroll starting "
                    + earlier.getFirst() + " first. Payrolls are submitted in date order.");
        }
        if (!period.endDate().isBefore(LocalDate.now(clock.withZone(zone)))) {
            throw new BusinessRuleException("PERIOD_NOT_OVER", "The period ends on " + period.endDate()
                    + ". Submit it after that day.");
        }
        computeAll(run, period);
        UUID by = CurrentUser.idOrNull();
        store.recordAction(runId, PayrollAction.COMPUTED, null, by);
        if (run.getEmployeeCount() == 0) {
            throw new BusinessRuleException("PAYROLL_EMPTY", "This payroll has no employees to pay.");
        }
        if (store.hasNegativeNet(runId)) {
            throw new BusinessRuleException("NEGATIVE_NET_PAY",
                    "Some employees have negative net pay. Reduce or stop their deductions first.");
        }
        run.submit(by, clock.instant());
        run = runs.saveAndFlush(run);
        store.recordAction(runId, PayrollAction.SUBMITTED, note(request), by);
        auditAction("PAYROLL_SUBMITTED", run, request);
        return toResponse(run);
    }

    @Transactional
    public PayrollRunResponse approve(UUID runId, PayrollActionRequest request) {
        PayrollRun run = lock(runId, request.version());
        requireStatus(run, PayrollStatus.SUBMITTED, "Only a submitted payroll can be approved.");
        UUID by = CurrentUser.idOrNull();
        if (settings.requireSeparateApprover() && by != null && by.equals(run.getSubmittedBy())) {
            throw new BusinessRuleException("SAME_APPROVER", "Another user must approve the payroll you submitted.");
        }
        run.approve(by, clock.instant());
        run = runs.saveAndFlush(run);
        store.recordAction(runId, PayrollAction.APPROVED, note(request), by);
        auditAction("PAYROLL_APPROVED", run, request);
        return toResponse(run);
    }

    /** A preparer can take back a submitted payroll; only an approver can return an approved one. */
    @Transactional
    public PayrollRunResponse returnToDraft(UUID runId, PayrollActionRequest request) {
        PayrollRun run = lock(runId, request.version());
        if (run.getStatus() != PayrollStatus.SUBMITTED && run.getStatus() != PayrollStatus.APPROVED) {
            throw new BusinessRuleException("PAYROLL_" + run.getStatus().name(),
                    "Only a submitted or approved payroll can be returned to draft.");
        }
        if (run.getStatus() == PayrollStatus.APPROVED && !CurrentUser.hasPermission(PermissionCodes.PAYROLL_APPROVE)) {
            throw new AccessDeniedException("Returning an approved payroll needs the approve permission");
        }
        String note = requireNote(request);
        run.returnToDraft();
        run = runs.saveAndFlush(run);
        store.recordAction(runId, PayrollAction.RETURNED, note, CurrentUser.idOrNull());
        auditAction("PAYROLL_RETURNED", run, request);
        return toResponse(run);
    }

    @Transactional
    public PayrollRunResponse finalizeRun(UUID runId, PayrollActionRequest request) {
        PayrollRun run = lock(runId, request.version());
        requireStatus(run, PayrollStatus.APPROVED, "Only an approved payroll can be finalized.");
        store.lock("finalize");
        if (!store.overpaidLoans(runId).isEmpty()) {
            throw new BusinessRuleException("LOAN_OVERPAID", "A loan deduction now exceeds the loan balance. "
                    + "Return the payroll to draft and submit it again.");
        }
        UUID by = CurrentUser.idOrNull();
        run.finalizeRun(by, clock.instant());
        run = runs.saveAndFlush(run);
        store.recordAction(runId, PayrollAction.FINALIZED, note(request), by);
        auditAction("PAYROLL_FINALIZED", run, request);
        return toResponse(run);
    }

    /** Cancelling frees the period's dates for a new payroll. The cancelled results stay on record. */
    @Transactional
    public PayrollRunResponse cancel(UUID runId, PayrollActionRequest request) {
        PayrollRun run = lock(runId, request.version());
        requireStatus(run, PayrollStatus.DRAFT, "Only a draft payroll can be cancelled. Return it to draft first.");
        String note = requireNote(request);
        UUID by = CurrentUser.idOrNull();
        run.cancel(note, by, clock.instant());
        run = runs.saveAndFlush(run);
        store.deactivatePeriod(run.getPeriodId());
        store.recordAction(runId, PayrollAction.CANCELLED, note, by);
        auditAction("PAYROLL_CANCELLED", run, request);
        return toResponse(run);
    }

    // ------------------------------------------------------------------ computation

    private void computeAll(PayrollRun run, Period period) {
        Context context = context(period);
        store.deleteDetails(run.getId(), null);
        Set<UUID> withItems = store.runItems(run.getId()).stream().map(RunItem::employeeId)
                .collect(Collectors.toSet());
        List<PayrollProfile> people = new ArrayList<>(employees.employedDuring(period.startDate(), period.endDate()));
        Set<UUID> included = people.stream().map(PayrollProfile::id).collect(Collectors.toSet());
        withItems.removeAll(included);
        people.addAll(employees.profiles(withItems).values());
        List<String> skipped = new ArrayList<>();
        for (PayrollProfile person : people) {
            computeEmployee(run, period, context, person).ifPresent(skipped::add);
        }
        run.computed(context.snapshot(), skipped.isEmpty() ? null : String.join("\n", skipped),
                CurrentUser.idOrNull(), clock.instant());
        updateTotals(run);
    }

    private void recomputeOne(PayrollRun run, UUID employeeId) {
        Period period = store.period(run.getPeriodId()).orElseThrow();
        Context context = context(period);
        store.deleteDetails(run.getId(), employeeId);
        PayrollProfile person = employees.profiles(List.of(employeeId)).get(employeeId);
        Optional<String> skipped = computeEmployee(run, period, context, person);
        if (skipped.isPresent()) {
            throw new BusinessRuleException("EMPLOYEE_NOT_PAYABLE", skipped.get());
        }
        updateTotals(run);
    }

    /** @return why the employee was left out, if they were */
    private Optional<String> computeEmployee(PayrollRun run, Period period, Context context, PayrollProfile person) {
        List<DtrDayResponse> days = dtr.dtr(person.id(), period.startDate(), period.endDate()).days();
        LocalDate lastEmployed = days.stream().filter(d -> d.status() != DtrStatus.NOT_EMPLOYED)
                .map(DtrDayResponse::date).reduce((a, b) -> b).orElse(period.endDate());
        List<Rate> rates = employees.rates(person.id());
        Optional<Rate> found = rates.stream().filter(r -> r.covers(lastEmployed)).findFirst()
                .or(() -> rates.stream().filter(r -> !r.effectiveFrom().isAfter(lastEmployed)).reduce((a, b) -> b));
        if (found.isEmpty()) {
            return Optional.of(person.employeeNumber() + " " + person.name() + ": no compensation rate.");
        }
        Rate rate = found.get();
        List<String> warnings = new ArrayList<>();
        if (days.stream().anyMatch(d -> d.status() != DtrStatus.NOT_EMPLOYED && !rate.covers(d.date()))) {
            warnings.add("The rate changed during the period: all days use the rate effective "
                    + rate.effectiveFrom() + ". Add an adjustment for days at another rate.");
        }

        List<PayInput.Item> items = new ArrayList<>(employeePay.recurringItems(person.id(), period.startDate(),
                period.endDate()));
        store.runItems(run.getId()).stream().filter(i -> i.employeeId().equals(person.id()))
                .forEach(i -> items.add(new PayInput.Item(i.kind(), "ADJUSTMENT", i.label(), i.amount(),
                        i.taxable())));
        Map<String, BigDecimal> already = period.portion() == ContributionPortion.NONE ? Map.of()
                : store.contributionsInMonth(person.id(), YearMonth.from(period.endDate()));

        PayResult result = PayCalculator.compute(new PayInput(context.rules(), period.frequency(), period.portion(),
                rate.type(), rate.amount(), days, items, employeePay.loansDue(person.id(), period.endDate()),
                context.contributions(), context.tax(), already));
        warnings.addAll(result.warnings());
        store.insertDetail(new Detail(UUID.randomUUID(), run.getId(), person.id(), person.employeeNumber(),
                person.name(), person.departmentName(), person.positionTitle(), rate.type(), rate.amount(),
                result.dailyRate(), result.monthlyBasis(), result.daysWorked(), result.daysAbsent(),
                result.lateUndertimeMinutes(), result.overtimeMinutes(), result.paidLeaveDays(),
                result.unpaidLeaveDays(), result.grossPay(), result.taxableIncome(), result.employeeContributions(),
                result.employerContributions(), result.withholdingTax(), result.otherDeductions(), result.netPay(),
                warnings.isEmpty() ? null : String.join("\n", warnings)), result.lines());
        return Optional.empty();
    }

    private record Context(PayRules rules, Map<ContributionType, ContributionSchedule> contributions, TaxSchedule tax,
                           String snapshot) {
    }

    /** The settings and tables in effect on the period's last day. */
    private Context context(Period period) {
        PayRules rules = settings.rules();
        LocalDate on = period.endDate();
        Map<ContributionType, ContributionSchedule> contributions = new EnumMap<>(ContributionType.class);
        if (period.portion() != ContributionPortion.NONE) {
            contributions.putAll(tables.contributionsOn(on));
            for (ContributionType type : ContributionType.values()) {
                if (!contributions.containsKey(type)) {
                    throw new BusinessRuleException("CONTRIBUTION_TABLE_MISSING", "No " + label(type)
                            + " contribution table is in effect on " + on + ". Add it under Payroll Setup.");
                }
            }
        }
        TaxSchedule tax = tables.taxOn(period.frequency(), on).orElseThrow(() -> new BusinessRuleException(
                "TAX_TABLE_MISSING", "No " + frequency(period) + " withholding tax table is in effect on " + on
                + ". Add it under Payroll Setup."));
        String snapshot = "Work days per year " + rules.workDaysPerYear() + "; hours per day " + rules.hoursPerDay()
                + "; rest day " + rules.restDayRate() + "; special holiday " + rules.specialHolidayRate()
                + " (on a rest day " + rules.specialHolidayRestRate() + "); regular holiday "
                + rules.regularHolidayRate() + " (on a rest day " + rules.regularHolidayRestRate() + "); overtime "
                + rules.overtimeRate() + " (rest day or holiday premium " + rules.overtimePremiumRate()
                + "); night differential " + rules.nightDifferentialRate() + "; tables in effect on " + on + ".";
        return new Context(rules, contributions, tax, snapshot);
    }

    private void updateTotals(PayrollRun run) {
        Object[] t = store.totals(run.getId());
        run.totals((Integer) t[0], (BigDecimal) t[1], (BigDecimal) t[2], (BigDecimal) t[3], (BigDecimal) t[4]);
        runs.saveAndFlush(run);
    }

    // ------------------------------------------------------------------ helpers

    private static void validatePeriod(CreatePayrollRequest r) {
        long days = ChronoUnit.DAYS.between(r.startDate(), r.endDate()) + 1;
        String expected = switch (r.frequency()) {
            case WEEKLY -> days == 7 ? null : "exactly 7 days";
            case SEMI_MONTHLY -> days >= 13 && days <= 16 ? null : "13 to 16 days";
            case MONTHLY -> days >= 28 && days <= 31 ? null : "28 to 31 days";
        };
        if (expected != null) {
            throw new BusinessRuleException("INVALID_PERIOD", "A " + r.frequency().name().toLowerCase(Locale.ROOT)
                    .replace('_', '-') + " period covers " + expected + "; these dates cover " + days + ".");
        }
        if (r.payDate().isBefore(r.startDate()) || r.payDate().isAfter(r.endDate().plusDays(31))) {
            throw new BusinessRuleException("INVALID_PERIOD",
                    "The pay date must fall between the period's start and 31 days after its end.");
        }
    }

    private PayrollRun find(UUID runId) {
        return runs.findById(runId).orElseThrow(() -> new NotFoundException("Payroll"));
    }

    private PayrollRun lock(UUID runId, Long version) {
        store.lock(runId.toString());
        PayrollRun run = find(runId);
        if (version != null) {
            ConflictException.requireVersion(version, run.getVersion());
        }
        return run;
    }

    private PayrollRun lockDraft(UUID runId, Long version) {
        PayrollRun run = lock(runId, version);
        requireStatus(run, PayrollStatus.DRAFT, "Only a draft payroll can be changed. Return it to draft first.");
        return run;
    }

    private static void requireStatus(PayrollRun run, PayrollStatus status, String message) {
        if (run.getStatus() != status) {
            throw new BusinessRuleException("PAYROLL_" + run.getStatus().name(), message);
        }
    }

    private static String note(PayrollActionRequest r) {
        return r.note() == null || r.note().isBlank() ? null : r.note().trim();
    }

    private static String requireNote(PayrollActionRequest r) {
        String note = note(r);
        if (note == null) {
            throw new BusinessRuleException("NOTE_REQUIRED", "Give a reason.");
        }
        return note;
    }

    private void auditAction(String action, PayrollRun run, PayrollActionRequest request) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("status", run.getStatus().name());
        details.put("employees", run.getEmployeeCount());
        details.put("totalNet", run.getTotalNet());
        if (note(request) != null) {
            details.put("note", note(request));
        }
        audit.record(AuditEvent.of(action, AuditOutcome.SUCCESS).entity("PAYROLL_RUN", run.getId()).details(details));
    }

    private static String label(ContributionType type) {
        return switch (type) {
            case SSS -> "SSS";
            case PHILHEALTH -> "PhilHealth";
            case PAGIBIG -> "Pag-IBIG";
        };
    }

    private static String frequency(Period period) {
        return period.frequency().name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private PayrollRunResponse toResponse(PayrollRun run) {
        Period period = store.period(run.getPeriodId()).orElseThrow();
        int warned = store.employeesWithWarnings(List.of(run.getId())).getOrDefault(run.getId(), 0);
        return toResponse(run, period, warned, userDirectory.usernames(actors(run).toList()));
    }

    private static Stream<UUID> actors(PayrollRun r) {
        return Stream.of(r.getComputedBy(), r.getSubmittedBy(), r.getApprovedBy(), r.getFinalizedBy(),
                r.getCancelledBy());
    }

    private static PayrollRunResponse toResponse(PayrollRun r, Period p, int warned, Map<UUID, String> names) {
        return new PayrollRunResponse(r.getId(), p.id(), p.frequency(), p.startDate(), p.endDate(), p.payDate(),
                p.portion(), r.getStatus(), r.getEmployeeCount(), r.getTotalGross(), r.getTotalDeductions(),
                r.getTotalNet(), r.getTotalEmployer(), warned,
                r.getRunWarnings() == null ? List.of() : List.of(r.getRunWarnings().split("\n")),
                name(names, r.getComputedBy()), r.getComputedAt(), name(names, r.getSubmittedBy()),
                r.getSubmittedAt(), name(names, r.getApprovedBy()), r.getApprovedAt(),
                name(names, r.getFinalizedBy()), r.getFinalizedAt(), name(names, r.getCancelledBy()),
                r.getCancelledAt(), r.getCancelReason(), r.getVersion());
    }

    private static String name(Map<UUID, String> names, UUID id) {
        return id == null ? null : names.get(id);
    }

    private static PayrollDetailResponse toResponse(Detail d, List<PayLine> lines) {
        return new PayrollDetailResponse(d.id(), d.runId(), d.employeeId(), d.employeeNumber(), d.employeeName(),
                d.departmentName(), d.positionTitle(), d.rateType(), d.rateAmount(), d.dailyRate(), d.monthlyBasis(),
                d.daysWorked(), d.daysAbsent(), d.lateUndertimeMinutes(), d.overtimeMinutes(), d.paidLeaveDays(),
                d.unpaidLeaveDays(), d.grossPay(), d.taxableIncome(), d.employeeContributions(),
                d.employerContributions(), d.withholdingTax(), d.otherDeductions(), d.netPay(),
                d.warnings() == null ? List.of() : List.of(d.warnings().split("\n")),
                lines.stream().map(l -> new PayLineResponse(l.category(), l.code(), l.label(), l.quantity(), l.unit(),
                        l.amount(), l.taxable(), l.loanId())).toList());
    }

    private static RunItemResponse toResponse(RunItem i, Map<UUID, String> names) {
        return new RunItemResponse(i.id(), i.runId(), i.employeeId(), i.kind(), i.label(), i.amount(), i.taxable(),
                i.reason(), name(names, i.createdBy()), i.createdAt());
    }
}
