package com.company.hris.leave.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.leave.BulkLeaveCreditRequest;
import com.company.hris.contracts.leave.BulkLeaveCreditResult;
import com.company.hris.contracts.leave.LeaveBalanceResponse;
import com.company.hris.contracts.leave.LeaveCreditRequest;
import com.company.hris.contracts.leave.LeaveEntryType;
import com.company.hris.contracts.leave.LeaveLedgerEntryResponse;
import com.company.hris.employee.application.EmployeeDirectory;
import com.company.hris.leave.domain.LeaveLedgerEntry;
import com.company.hris.leave.domain.LeaveType;
import com.company.hris.leave.infrastructure.LeaveDayStore;
import com.company.hris.leave.infrastructure.LeaveLedgerRepository;
import com.company.hris.leave.infrastructure.LeaveRequestRepository;
import com.company.hris.leave.infrastructure.LeaveTypeRepository;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

/**
 * Leave credits. A balance is never stored: it is the sum of the employee's ledger entries for a
 * type and year. Entries are insert-only; a mistake is corrected with an opposite adjustment.
 */
@Service
public class LeaveBalanceService {

    private final LeaveLedgerRepository ledger;
    private final LeaveRequestRepository requests;
    private final LeaveTypeRepository types;
    private final LeaveTypeService typeService;
    private final LeaveDayStore store;
    private final EmployeeDirectory employees;
    private final UserDirectory userDirectory;
    private final AuditService audit;
    private final Clock clock;

    public LeaveBalanceService(LeaveLedgerRepository ledger, LeaveRequestRepository requests, LeaveTypeRepository types,
                               LeaveTypeService typeService, LeaveDayStore store, EmployeeDirectory employees,
                               UserDirectory userDirectory, AuditService audit, Clock clock) {
        this.ledger = ledger;
        this.requests = requests;
        this.types = types;
        this.typeService = typeService;
        this.store = store;
        this.employees = employees;
        this.userDirectory = userDirectory;
        this.audit = audit;
        this.clock = clock;
    }

    /** Balances of every balance-tracked type that is active or has entries in the year. */
    @Transactional(readOnly = true)
    public List<LeaveBalanceResponse> balances(UUID employeeId, int year) {
        requireEmployee(employeeId);
        requireYear(year);
        List<LeaveLedgerEntry> entries = ledger.findForEmployee(employeeId, (short) year);
        Set<UUID> withEntries = new HashSet<>();
        entries.forEach(e -> withEntries.add(e.getLeaveType().getId()));
        List<LeaveBalanceResponse> result = new ArrayList<>();
        for (LeaveType type : types.findAllByOrderByCodeAsc()) {
            if (!type.isTracksBalance() || !(type.isActive() || withEntries.contains(type.getId()))) {
                continue;
            }
            BigDecimal credited = BigDecimal.ZERO;
            BigDecimal used = BigDecimal.ZERO;
            for (LeaveLedgerEntry e : entries) {
                if (!e.getLeaveType().getId().equals(type.getId())) {
                    continue;
                }
                switch (e.getEntryType()) {
                    case CREDIT, ADJUSTMENT -> credited = credited.add(e.getDays());
                    case USED, RESTORED -> used = used.subtract(e.getDays());
                }
            }
            BigDecimal pending = pending(employeeId, type.getId(), year);
            result.add(new LeaveBalanceResponse(type.getId(), type.getCode(), type.getName(), year, credited, used,
                    pending, credited.subtract(used).subtract(pending)));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<LeaveLedgerEntryResponse> history(UUID employeeId, int year) {
        requireEmployee(employeeId);
        requireYear(year);
        List<LeaveLedgerEntry> entries = ledger.findForEmployee(employeeId, (short) year);
        Map<UUID, String> usernames = userDirectory.usernames(entries.stream().map(LeaveLedgerEntry::getRecordedBy)
                .toList());
        return entries.stream().map(e -> new LeaveLedgerEntryResponse(e.getId(), e.getLeaveType().getCode(),
                e.getYear(), e.getEntryType(), e.getDays(), e.getLeaveRequestId(), e.getReason(),
                e.getRecordedBy() == null ? null : usernames.get(e.getRecordedBy()), e.getRecordedAt())).toList();
    }

    @Transactional
    public LeaveLedgerEntryResponse adjust(UUID employeeId, LeaveCreditRequest request) {
        requireEmployee(employeeId);
        requireYear(request.year());
        LeaveType type = balanceType(request.leaveTypeId());
        BigDecimal days = request.days();
        if (days.signum() == 0) {
            throw new BusinessRuleException("INVALID_DAYS", "Enter the days to add (positive) or remove (negative).");
        }
        store.lockBalance(employeeId, type.getId(), request.year());
        if (days.signum() < 0) {
            BigDecimal available = available(employeeId, type.getId(), request.year());
            if (available.add(days).signum() < 0) {
                throw new BusinessRuleException("NEGATIVE_BALANCE", "Only " + available.stripTrailingZeros()
                        .toPlainString() + " day(s) are available after pending leave, so "
                        + days.negate().stripTrailingZeros().toPlainString() + " cannot be removed.");
            }
        }
        LeaveLedgerEntry entry = ledger.saveAndFlush(new LeaveLedgerEntry(employeeId, type, request.year(),
                LeaveEntryType.ADJUSTMENT, days, null, request.reason().trim(), CurrentUser.idOrNull(),
                clock.instant()));
        audit.record(AuditEvent.of("LEAVE_CREDIT_ADJUSTED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employeeId)
                .details(Map.of("leaveType", type.getCode(), "year", request.year(), "days", days.toPlainString(),
                        "reason", entry.getReason())));
        return new LeaveLedgerEntryResponse(entry.getId(), type.getCode(), request.year(), entry.getEntryType(),
                entry.getDays(), null, entry.getReason(),
                entry.getRecordedBy() == null ? null
                        : userDirectory.usernames(List.of(entry.getRecordedBy())).get(entry.getRecordedBy()),
                entry.getRecordedAt());
    }

    @Transactional
    public BulkLeaveCreditResult creditAll(BulkLeaveCreditRequest request) {
        requireYear(request.year());
        LeaveType type = balanceType(request.leaveTypeId());
        if (!type.isActive()) {
            throw new BusinessRuleException("INACTIVE_LEAVE_TYPE", "This leave type is inactive.");
        }
        List<UUID> current = employees.currentEmployeeIds();
        Set<UUID> already = current.isEmpty() ? Set.of()
                : new HashSet<>(ledger.findCredited(type.getId(), (short) request.year(), current));
        UUID by = CurrentUser.idOrNull();
        var now = clock.instant();
        String reason = request.reason().trim();
        List<LeaveLedgerEntry> credits = current.stream().filter(id -> !already.contains(id))
                .map(id -> new LeaveLedgerEntry(id, type, request.year(), LeaveEntryType.CREDIT, request.days(), null,
                        reason, by, now))
                .toList();
        ledger.saveAllAndFlush(credits);
        audit.record(AuditEvent.of("LEAVE_CREDITS_GRANTED", AuditOutcome.SUCCESS)
                .entity("LEAVE_TYPE", type.getId())
                .details(Map.of("leaveType", type.getCode(), "year", request.year(),
                        "days", request.days().toPlainString(), "employees", credits.size(),
                        "skipped", already.size(), "reason", reason)));
        return new BulkLeaveCreditResult(credits.size(), already.size());
    }

    /** Ledger balance less pending leave. Call with the balance lock held when the answer guards a change. */
    BigDecimal available(UUID employeeId, UUID typeId, int year) {
        return ledger.balance(employeeId, typeId, (short) year).subtract(pending(employeeId, typeId, year));
    }

    BigDecimal ledgerBalance(UUID employeeId, UUID typeId, int year) {
        return ledger.balance(employeeId, typeId, (short) year);
    }

    private BigDecimal pending(UUID employeeId, UUID typeId, int year) {
        return requests.pendingDays(employeeId, typeId, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
    }

    private LeaveType balanceType(UUID id) {
        LeaveType type = typeService.require(id);
        if (!type.isTracksBalance()) {
            throw new BusinessRuleException("NO_BALANCE", type.getCode() + " does not use credits, so it has no "
                    + "balance to change.");
        }
        return type;
    }

    private void requireEmployee(UUID employeeId) {
        if (!employees.exists(employeeId)) {
            throw new NotFoundException("Employee");
        }
    }

    static void requireYear(int year) {
        if (year < 2000 || year > 2100) {
            throw new BusinessRuleException("INVALID_YEAR", "Choose a year between 2000 and 2100.");
        }
    }
}
