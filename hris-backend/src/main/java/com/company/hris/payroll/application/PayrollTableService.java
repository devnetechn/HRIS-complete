package com.company.hris.payroll.application;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.payroll.ContributionBracket;
import com.company.hris.contracts.payroll.ContributionTableRequest;
import com.company.hris.contracts.payroll.ContributionTableResponse;
import com.company.hris.contracts.payroll.ContributionType;
import com.company.hris.contracts.payroll.PayFrequency;
import com.company.hris.contracts.payroll.TaxBracket;
import com.company.hris.contracts.payroll.TaxTableRequest;
import com.company.hris.contracts.payroll.TaxTableResponse;
import com.company.hris.payroll.domain.ContributionSchedule;
import com.company.hris.payroll.domain.TaxSchedule;
import com.company.hris.payroll.infrastructure.PayrollTableStore;
import com.company.hris.payroll.infrastructure.PayrollTableStore.Header;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

/**
 * Government contribution and withholding tax tables, entered from the official circulars. Nothing is
 * built in. A table is never edited: adding one closes the table before it, and a table can be deleted
 * only while no computed payroll uses its dates.
 */
@Service
public class PayrollTableService {

    private static final String CONTRIBUTION = "contribution_tables";
    private static final String TAX = "tax_tables";

    private final PayrollTableStore store;
    private final UserDirectory userDirectory;
    private final AuditService audit;

    public PayrollTableService(PayrollTableStore store, UserDirectory userDirectory, AuditService audit) {
        this.store = store;
        this.userDirectory = userDirectory;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ contribution tables

    @Transactional(readOnly = true)
    public List<ContributionTableResponse> contributionTables() {
        List<Header> headers = store.contributionTables();
        Map<UUID, String> names = names(headers);
        return headers.stream().map(h -> contribution(h, names)).toList();
    }

    @Transactional
    public ContributionTableResponse addContribution(ContributionTableRequest request) {
        validate(() -> new ContributionSchedule(request.brackets()));
        request.brackets().forEach(PayrollTableService::checkBase);
        String kind = request.type().name();
        store.lockKind(CONTRIBUTION, kind);
        closePrevious(CONTRIBUTION, "contribution_type", kind, request.effectiveFrom());
        UUID id = store.insertContribution(request.type(), request.effectiveFrom(), request.source().trim(),
                CurrentUser.idOrNull(), request.brackets());
        audit.record(AuditEvent.of("CONTRIBUTION_TABLE_ADDED", AuditOutcome.SUCCESS).entity("CONTRIBUTION_TABLE", id)
                .details(Map.of("type", kind, "effectiveFrom", request.effectiveFrom().toString(),
                        "brackets", request.brackets().size(), "source", request.source().trim())));
        Header h = store.contributionTable(id).orElseThrow();
        return contribution(h, names(List.of(h)));
    }

    @Transactional
    public void deleteContribution(UUID id) {
        Header h = store.contributionTable(id).orElseThrow(() -> new NotFoundException("Contribution table"));
        store.lockKind(CONTRIBUTION, h.kind());
        delete(CONTRIBUTION, "contribution_type", h);
        audit.record(AuditEvent.of("CONTRIBUTION_TABLE_DELETED", AuditOutcome.SUCCESS).entity("CONTRIBUTION_TABLE", id)
                .details(Map.of("type", h.kind(), "effectiveFrom", h.effectiveFrom().toString())));
    }

    /** The tables in effect on a date; a missing type is left out. */
    @Transactional(readOnly = true)
    public Map<ContributionType, ContributionSchedule> contributionsOn(LocalDate date) {
        Map<ContributionType, ContributionSchedule> result = new EnumMap<>(ContributionType.class);
        for (ContributionType type : ContributionType.values()) {
            store.effectiveContribution(type, date).ifPresent(h ->
                    result.put(type, new ContributionSchedule(store.contributionBrackets(h.id()))));
        }
        return result;
    }

    // ------------------------------------------------------------------ tax tables

    @Transactional(readOnly = true)
    public List<TaxTableResponse> taxTables() {
        List<Header> headers = store.taxTables();
        Map<UUID, String> names = names(headers);
        return headers.stream().map(h -> tax(h, names)).toList();
    }

    @Transactional
    public TaxTableResponse addTax(TaxTableRequest request) {
        validate(() -> new TaxSchedule(request.brackets()));
        for (int i = 0; i < request.brackets().size(); i++) {
            TaxBracket b = request.brackets().get(i);
            if (b.excessOver().compareTo(b.lowerBound()) > 0) {
                throw new BusinessRuleException("INVALID_BRACKETS", "Bracket " + (i + 1)
                        + ": the amount the rate applies over cannot be above the bracket's lower limit.");
            }
        }
        String kind = request.frequency().name();
        store.lockKind(TAX, kind);
        closePrevious(TAX, "pay_frequency", kind, request.effectiveFrom());
        UUID id = store.insertTax(request.frequency(), request.effectiveFrom(), request.source().trim(),
                CurrentUser.idOrNull(), request.brackets());
        audit.record(AuditEvent.of("TAX_TABLE_ADDED", AuditOutcome.SUCCESS).entity("TAX_TABLE", id)
                .details(Map.of("frequency", kind, "effectiveFrom", request.effectiveFrom().toString(),
                        "brackets", request.brackets().size(), "source", request.source().trim())));
        Header h = store.taxTable(id).orElseThrow();
        return tax(h, names(List.of(h)));
    }

    @Transactional
    public void deleteTax(UUID id) {
        Header h = store.taxTable(id).orElseThrow(() -> new NotFoundException("Tax table"));
        store.lockKind(TAX, h.kind());
        delete(TAX, "pay_frequency", h);
        audit.record(AuditEvent.of("TAX_TABLE_DELETED", AuditOutcome.SUCCESS).entity("TAX_TABLE", id)
                .details(Map.of("frequency", h.kind(), "effectiveFrom", h.effectiveFrom().toString())));
    }

    @Transactional(readOnly = true)
    public Optional<TaxSchedule> taxOn(PayFrequency frequency, LocalDate date) {
        return store.effectiveTax(frequency, date).map(h -> new TaxSchedule(store.taxBrackets(h.id())));
    }

    // ------------------------------------------------------------------ shared rules

    /** A new table must start after the latest one, which then ends the day before. */
    private void closePrevious(String table, String kindColumn, String kind, LocalDate from) {
        Optional<Header> latest = store.latest(table, kindColumn, kind);
        if (latest.isEmpty()) {
            return;
        }
        Header previous = latest.get();
        if (!from.isAfter(previous.effectiveFrom())) {
            throw new BusinessRuleException("TABLE_DATE_TAKEN", "A newer table already starts on "
                    + previous.effectiveFrom() + ". A new table must start after it.");
        }
        if (store.usedByPayroll(from, previous.effectiveTo())) {
            throw new BusinessRuleException("TABLE_IN_USE", "A computed payroll already uses the current table on or "
                    + "after " + from + ". Cancel or finalize it first, or choose a later date.");
        }
        store.setEffectiveTo(table, previous.id(), from.minusDays(1));
    }

    /** Only the latest table of its kind can be deleted, and only while no computed payroll uses it. */
    private void delete(String table, String kindColumn, Header h) {
        Header latest = store.latest(table, kindColumn, h.kind()).orElseThrow();
        if (!latest.id().equals(h.id())) {
            throw new BusinessRuleException("TABLE_NOT_LATEST", "Only the latest table can be deleted.");
        }
        if (store.usedByPayroll(h.effectiveFrom(), h.effectiveTo())) {
            throw new BusinessRuleException("TABLE_IN_USE", "A computed payroll uses this table; it cannot be deleted.");
        }
        store.delete(table, h.id());
        // the table before it becomes open-ended again
        store.latest(table, kindColumn, h.kind()).ifPresent(previous -> store.setEffectiveTo(table, previous.id(), null));
    }

    private static void validate(Runnable check) {
        try {
            check.run();
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("INVALID_BRACKETS", e.getMessage());
        }
    }

    private static void checkBase(ContributionBracket b) {
        if (b.baseFloor() != null && b.baseCeiling() != null && b.baseFloor().compareTo(b.baseCeiling()) > 0) {
            throw new BusinessRuleException("INVALID_BRACKETS", "A bracket's minimum base is above its maximum base.");
        }
    }

    private Map<UUID, String> names(List<Header> headers) {
        return userDirectory.usernames(headers.stream().map(Header::createdBy).toList());
    }

    private static String name(Map<UUID, String> names, Header h) {
        return h.createdBy() == null ? null : names.get(h.createdBy());
    }

    private ContributionTableResponse contribution(Header h, Map<UUID, String> names) {
        return new ContributionTableResponse(h.id(), ContributionType.valueOf(h.kind()), h.effectiveFrom(),
                h.effectiveTo(), h.source(), store.contributionBrackets(h.id()), name(names, h), h.createdAt());
    }

    private TaxTableResponse tax(Header h, Map<UUID, String> names) {
        return new TaxTableResponse(h.id(), PayFrequency.valueOf(h.kind()), h.effectiveFrom(), h.effectiveTo(),
                h.source(), store.taxBrackets(h.id()), name(names, h), h.createdAt());
    }
}
