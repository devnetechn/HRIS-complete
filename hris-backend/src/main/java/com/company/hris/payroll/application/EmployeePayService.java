package com.company.hris.payroll.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.ConflictException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.payroll.LoanRequest;
import com.company.hris.contracts.payroll.LoanResponse;
import com.company.hris.contracts.payroll.LoanStatus;
import com.company.hris.contracts.payroll.PayItemKind;
import com.company.hris.contracts.payroll.PayItemRequest;
import com.company.hris.contracts.payroll.PayItemResponse;
import com.company.hris.contracts.payroll.StopLoanRequest;
import com.company.hris.employee.application.EmployeeDirectory;
import com.company.hris.payroll.domain.EmployeeLoan;
import com.company.hris.payroll.domain.EmployeePayItem;
import com.company.hris.payroll.domain.PayInput;
import com.company.hris.payroll.infrastructure.EmployeeLoanRepository;
import com.company.hris.payroll.infrastructure.EmployeePayItemRepository;
import com.company.hris.payroll.infrastructure.PayrollStore;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

/** Loans and recurring allowances and deductions of an employee. */
@Service
public class EmployeePayService {

    private final EmployeeLoanRepository loans;
    private final EmployeePayItemRepository items;
    private final PayrollStore store;
    private final EmployeeDirectory employees;
    private final UserDirectory userDirectory;
    private final AuditService audit;
    private final Clock clock;

    public EmployeePayService(EmployeeLoanRepository loans, EmployeePayItemRepository items, PayrollStore store,
                              EmployeeDirectory employees, UserDirectory userDirectory, AuditService audit,
                              Clock clock) {
        this.loans = loans;
        this.items = items;
        this.store = store;
        this.employees = employees;
        this.userDirectory = userDirectory;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ loans

    @Transactional(readOnly = true)
    public List<LoanResponse> loans(UUID employeeId) {
        requireEmployee(employeeId);
        List<EmployeeLoan> found = loans.findByEmployeeIdOrderByStartDateDescCreatedAtDesc(employeeId);
        Map<UUID, BigDecimal> paid = store.loanPayments(found.stream().map(EmployeeLoan::getId).toList());
        Map<UUID, String> names = userDirectory.usernames(found.stream().map(EmployeeLoan::getCreatedBy).toList());
        return found.stream().map(l -> toResponse(l, paid, names)).toList();
    }

    @Transactional
    public LoanResponse addLoan(UUID employeeId, LoanRequest request) {
        requireEmployee(employeeId);
        if (request.amortization().compareTo(request.principal()) > 0) {
            throw new BusinessRuleException("INVALID_AMORTIZATION", "The deduction per payroll cannot exceed the loan.");
        }
        EmployeeLoan loan = loans.saveAndFlush(new EmployeeLoan(employeeId, request.loanType(),
                request.description().trim(), request.principal(), request.amortization(), request.startDate(),
                CurrentUser.idOrNull(), clock.instant()));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("loanType", request.loanType().name());
        details.put("principal", request.principal());
        details.put("amortization", request.amortization());
        details.put("startDate", request.startDate().toString());
        audit.record(AuditEvent.of("LOAN_ADDED", AuditOutcome.SUCCESS).entity("EMPLOYEE_LOAN", loan.getId())
                .details(details));
        return toResponse(loan, Map.of(), userDirectory.usernames(Collections.singletonList(loan.getCreatedBy())));
    }

    @Transactional
    public LoanResponse stopLoan(UUID employeeId, UUID loanId, StopLoanRequest request) {
        EmployeeLoan loan = loans.findById(loanId).filter(l -> l.getEmployeeId().equals(employeeId))
                .orElseThrow(() -> new NotFoundException("Loan"));
        ConflictException.requireVersion(request.version(), loan.getVersion());
        if (loan.getStatus() == LoanStatus.STOPPED) {
            throw new BusinessRuleException("LOAN_STOPPED", "This loan is already stopped.");
        }
        loan.stop(request.reason().trim());
        loan = loans.saveAndFlush(loan);
        audit.record(AuditEvent.of("LOAN_STOPPED", AuditOutcome.SUCCESS).entity("EMPLOYEE_LOAN", loanId)
                .details(Map.of("reason", loan.getStopReason())));
        Map<UUID, BigDecimal> paid = store.loanPayments(List.of(loanId));
        return toResponse(loan, paid, userDirectory.usernames(Collections.singletonList(loan.getCreatedBy())));
    }

    /** Active loans with a balance that payroll should deduct from in a period ending on {@code end}. */
    @Transactional(readOnly = true)
    public List<PayInput.LoanDue> loansDue(UUID employeeId, LocalDate end) {
        List<EmployeeLoan> active = loans.findByEmployeeIdOrderByStartDateDescCreatedAtDesc(employeeId).stream()
                .filter(l -> l.getStatus() == LoanStatus.ACTIVE && !l.getStartDate().isAfter(end))
                .toList()
                .reversed();
        Map<UUID, BigDecimal> paid = store.loanPayments(active.stream().map(EmployeeLoan::getId).toList());
        return active.stream()
                .map(l -> new PayInput.LoanDue(l.getId(), l.getDescription(), l.getAmortization(),
                        l.getPrincipal().subtract(paid.getOrDefault(l.getId(), BigDecimal.ZERO))))
                .filter(d -> d.balance().signum() > 0)
                .toList();
    }

    // ------------------------------------------------------------------ recurring items

    @Transactional(readOnly = true)
    public List<PayItemResponse> payItems(UUID employeeId) {
        requireEmployee(employeeId);
        return items.findByEmployeeIdOrderByEffectiveFromDesc(employeeId).stream()
                .map(EmployeePayService::toResponse).toList();
    }

    @Transactional
    public PayItemResponse addPayItem(UUID employeeId, PayItemRequest request) {
        requireEmployee(employeeId);
        EmployeePayItem item = new EmployeePayItem(employeeId, CurrentUser.idOrNull(), clock.instant());
        apply(item, request);
        item = items.saveAndFlush(item);
        auditItem("PAY_ITEM_ADDED", item);
        return toResponse(item);
    }

    @Transactional
    public PayItemResponse updatePayItem(UUID employeeId, UUID itemId, PayItemRequest request) {
        EmployeePayItem item = findItem(employeeId, itemId);
        ConflictException.requireVersion(request.version(), item.getVersion());
        apply(item, request);
        item = items.saveAndFlush(item);
        auditItem("PAY_ITEM_UPDATED", item);
        return toResponse(item);
    }

    @Transactional
    public void deletePayItem(UUID employeeId, UUID itemId) {
        EmployeePayItem item = findItem(employeeId, itemId);
        auditItem("PAY_ITEM_DELETED", item);
        items.delete(item);
    }

    /** Recurring items effective on any date of the period, as payroll input. */
    @Transactional(readOnly = true)
    public List<PayInput.Item> recurringItems(UUID employeeId, LocalDate start, LocalDate end) {
        return items.findByEmployeeIdOrderByEffectiveFromDesc(employeeId).stream()
                .filter(i -> i.overlaps(start, end))
                .sorted(java.util.Comparator.comparing(EmployeePayItem::getName))
                .map(i -> new PayInput.Item(i.getKind(), i.getKind() == PayItemKind.EARNING ? "ALLOWANCE" : "DEDUCTION",
                        i.getName(), i.getAmount(), i.isTaxable()))
                .toList();
    }

    private void apply(EmployeePayItem item, PayItemRequest r) {
        if (r.effectiveTo() != null && r.effectiveTo().isBefore(r.effectiveFrom())) {
            throw new BusinessRuleException("INVALID_RANGE", "The end date cannot be before the start date.");
        }
        if (r.kind() == PayItemKind.DEDUCTION && r.taxable()) {
            throw new BusinessRuleException("INVALID_PAY_ITEM", "Only earnings can be taxable.");
        }
        item.update(r.kind(), r.name().trim(), r.amount(), r.taxable(), r.effectiveFrom(), r.effectiveTo());
    }

    private EmployeePayItem findItem(UUID employeeId, UUID itemId) {
        return items.findById(itemId).filter(i -> i.getEmployeeId().equals(employeeId))
                .orElseThrow(() -> new NotFoundException("Pay item"));
    }

    private void auditItem(String action, EmployeePayItem item) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("employeeId", item.getEmployeeId().toString());
        details.put("kind", item.getKind().name());
        details.put("name", item.getName());
        details.put("amount", item.getAmount());
        details.put("taxable", item.isTaxable());
        details.put("effectiveFrom", item.getEffectiveFrom().toString());
        details.put("effectiveTo", item.getEffectiveTo() == null ? "open" : item.getEffectiveTo().toString());
        audit.record(AuditEvent.of(action, AuditOutcome.SUCCESS).entity("PAY_ITEM", item.getId()).details(details));
    }

    private void requireEmployee(UUID employeeId) {
        if (!employees.exists(employeeId)) {
            throw new NotFoundException("Employee");
        }
    }

    private static LoanResponse toResponse(EmployeeLoan l, Map<UUID, BigDecimal> paid, Map<UUID, String> names) {
        BigDecimal paidAmount = paid.getOrDefault(l.getId(), BigDecimal.ZERO).setScale(2);
        return new LoanResponse(l.getId(), l.getEmployeeId(), l.getLoanType(), l.getDescription(), l.getPrincipal(),
                l.getAmortization(), l.getStartDate(), l.getStatus(), l.getStopReason(), paidAmount,
                l.getPrincipal().subtract(paidAmount), l.getCreatedBy() == null ? null : names.get(l.getCreatedBy()),
                l.getCreatedAt(), l.getVersion());
    }

    private static PayItemResponse toResponse(EmployeePayItem i) {
        return new PayItemResponse(i.getId(), i.getEmployeeId(), i.getKind(), i.getName(), i.getAmount(),
                i.isTaxable(), i.getEffectiveFrom(), i.getEffectiveTo(), i.getVersion());
    }
}
