package com.company.hris.employee.application;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.employee.CompensationRateRequest;
import com.company.hris.contracts.employee.CompensationRateResponse;
import com.company.hris.employee.domain.CompensationRate;
import com.company.hris.employee.domain.Employee;
import com.company.hris.employee.infrastructure.CompensationRateRepository;
import com.company.hris.employee.infrastructure.EmployeeRepository;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

/**
 * Effective-dated pay rates. A new rate closes the current one on the day before it starts.
 * Rates are never edited or deleted; payroll (Phase 5) handles corrections through adjustments.
 */
@Service
public class CompensationService {

    private final CompensationRateRepository rates;
    private final EmployeeRepository employees;
    private final EmployeeMapper mapper;
    private final UserDirectory userDirectory;
    private final AuditService audit;
    private final Clock clock;

    public CompensationService(CompensationRateRepository rates, EmployeeRepository employees, EmployeeMapper mapper,
                               UserDirectory userDirectory, AuditService audit, Clock clock) {
        this.rates = rates;
        this.employees = employees;
        this.mapper = mapper;
        this.userDirectory = userDirectory;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CompensationRateResponse> list(UUID employeeId) {
        requireEmployee(employeeId);
        List<CompensationRate> history = rates.findByEmployeeIdOrderByEffectiveFromDesc(employeeId);
        Map<UUID, String> usernames = userDirectory.usernames(history.stream().map(CompensationRate::getRecordedBy).toList());
        return history.stream().map(rate -> mapper.rate(rate, usernames)).toList();
    }

    @Transactional
    public CompensationRateResponse add(UUID employeeId, CompensationRateRequest request) {
        Employee employee = employees.findDetailed(employeeId).orElseThrow(() -> new NotFoundException("Employee"));
        CompensationRate rate = addRate(employee, request);
        return mapper.rate(rate, userDirectory.usernames(List.of(rate.getRecordedBy())));
    }

    /** Used by employee creation as well; the caller has already loaded the employee. */
    CompensationRate addRate(Employee employee, CompensationRateRequest request) {
        if (request.effectiveFrom().isBefore(employee.getEmployment().getHireDate())) {
            throw new BusinessRuleException("INVALID_DATE", "A rate cannot start before the hire date ("
                    + employee.getEmployment().getHireDate() + ").");
        }
        List<CompensationRate> history = rates.findByEmployeeIdOrderByEffectiveFromDesc(employee.getId());
        if (!history.isEmpty()) {
            CompensationRate latest = history.getFirst();
            if (!request.effectiveFrom().isAfter(latest.getEffectiveFrom())) {
                throw new BusinessRuleException("INVALID_DATE", "A new rate must start after the current rate ("
                        + latest.getEffectiveFrom() + "). Rates cannot be back-dated or edited.");
            }
            if (latest.isOpen()) {
                latest.closeOn(request.effectiveFrom().minusDays(1));
                // Flush the closing update before inserting: the no-overlap constraint is checked per row.
                rates.flush();
            }
        }
        CompensationRate rate = rates.saveAndFlush(new CompensationRate(employee, request.rateType(), request.amount(),
                request.effectiveFrom(), request.reason().trim(), CurrentUser.idOrNull(), clock.instant()));
        // Amounts stay out of the audit log: it is readable by administrators who may not see pay.
        audit.record(AuditEvent.of("COMPENSATION_RATE_ADDED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employee.getId())
                .details(Map.of("rateType", rate.getRateType().name(),
                        "effectiveFrom", rate.getEffectiveFrom().toString())));
        return rate;
    }

    private void requireEmployee(UUID employeeId) {
        if (!employees.existsById(employeeId)) {
            throw new NotFoundException("Employee");
        }
    }
}
