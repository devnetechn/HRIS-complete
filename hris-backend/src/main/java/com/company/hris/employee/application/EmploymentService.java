package com.company.hris.employee.application;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.ConflictException;
import com.company.hris.contracts.employee.EmployeeDetailResponse;
import com.company.hris.contracts.employee.EmploymentChangeRequest;
import com.company.hris.contracts.employee.EmploymentChangeType;
import com.company.hris.employee.domain.Employee;
import com.company.hris.employee.domain.EmploymentChangePolicy;
import com.company.hris.employee.domain.EmploymentDetails;
import com.company.hris.employee.domain.EmploymentHistoryEntry;
import com.company.hris.employee.domain.Position;
import com.company.hris.employee.infrastructure.EmploymentHistoryRepository;
import com.company.hris.security.application.CurrentUser;

/** Records dated employment changes; every change appends a history snapshot. */
@Service
public class EmploymentService {

    private final EmployeeService employees;
    private final EmploymentHistoryRepository history;
    private final EmployeeMapper mapper;
    private final AuditService audit;
    private final EntityManager entityManager;
    private final java.time.Clock clock;

    public EmploymentService(EmployeeService employees, EmploymentHistoryRepository history, EmployeeMapper mapper,
                             AuditService audit, EntityManager entityManager, java.time.Clock clock) {
        this.employees = employees;
        this.history = history;
        this.mapper = mapper;
        this.audit = audit;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Transactional
    public EmployeeDetailResponse change(UUID employeeId, EmploymentChangeRequest request) {
        Employee employee = employees.loadDetailed(employeeId);
        ConflictException.requireVersion(request.version(), employee.getVersion());

        Position position = request.positionId() == null ? null
                : employees.resolvePosition(request.positionId(), request.departmentId());
        boolean supervisorChanged = request.changeType() == EmploymentChangeType.SUPERVISOR_CHANGE
                || request.supervisorId() != null;
        Employee supervisor = request.supervisorId() == null ? null : employees.load(request.supervisorId());

        EmploymentDetails details = employee.getEmployment();
        EmploymentChangePolicy.apply(details,
                new EmploymentChangePolicy.Change(request.changeType(), request.effectiveDate(), position,
                        request.employmentType(), request.employmentStatus(), supervisor, supervisorChanged,
                        request.remarks()),
                employees.today(), history.findLatestEffectiveDate(employeeId));

        // The change lives in employment_details: lock the employee row and bump its version now, so
        // concurrent changes conflict and the response carries the new version.
        entityManager.lock(employee, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        String remarks = request.remarks() == null || request.remarks().isBlank() ? null : request.remarks().trim();
        history.save(EmploymentHistoryEntry.snapshot(details, request.changeType(), request.effectiveDate(), remarks,
                CurrentUser.idOrNull(), clock.instant()));
        entityManager.flush();

        Map<String, Object> auditDetails = new LinkedHashMap<>();
        auditDetails.put("changeType", request.changeType().name());
        auditDetails.put("effectiveDate", request.effectiveDate().toString());
        auditDetails.put("status", details.getEmploymentStatus().name());
        auditDetails.put("position", details.getPosition().getTitle());
        audit.record(AuditEvent.of("EMPLOYMENT_CHANGED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employee.getId())
                .details(auditDetails));
        return mapper.detail(employee);
    }
}
