package com.company.hris.employee.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.ConflictException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.config.HrisProperties;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.common.PageResponse;
import com.company.hris.contracts.employee.CreateEmployeeRequest;
import com.company.hris.contracts.employee.EmployeeDetailResponse;
import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.employee.EmploymentChangeType;
import com.company.hris.contracts.employee.EmploymentHistoryResponse;
import com.company.hris.contracts.employee.EmploymentInfoRequest;
import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.contracts.employee.GovernmentIdsRequest;
import com.company.hris.contracts.employee.GovernmentIdsResponse;
import com.company.hris.contracts.employee.PersonalInfoRequest;
import com.company.hris.employee.domain.Employee;
import com.company.hris.employee.domain.EmploymentChangePolicy;
import com.company.hris.employee.domain.EmploymentDetails;
import com.company.hris.employee.domain.EmploymentHistoryEntry;
import com.company.hris.employee.domain.PersonalInfo;
import com.company.hris.employee.domain.Position;
import com.company.hris.employee.infrastructure.EmployeeRepository;
import com.company.hris.employee.infrastructure.EmploymentHistoryRepository;
import com.company.hris.employee.infrastructure.PositionRepository;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

@Service
public class EmployeeService {

    private static final int MAX_PAGE_SIZE = 200;
    private static final int MINIMUM_AGE = 15;

    private final EmployeeRepository employees;
    private final PositionRepository positions;
    private final EmploymentHistoryRepository history;
    private final EmployeeNumberGenerator numberGenerator;
    private final GovernmentIdService governmentIds;
    private final CompensationService compensation;
    private final EmployeeMapper mapper;
    private final UserDirectory userDirectory;
    private final AuditService audit;
    private final Clock clock;
    private final HrisProperties properties;

    public EmployeeService(EmployeeRepository employees, PositionRepository positions,
                           EmploymentHistoryRepository history, EmployeeNumberGenerator numberGenerator,
                           GovernmentIdService governmentIds, CompensationService compensation,
                           EmployeeMapper mapper, UserDirectory userDirectory, AuditService audit, Clock clock,
                           HrisProperties properties) {
        this.employees = employees;
        this.positions = positions;
        this.history = history;
        this.numberGenerator = numberGenerator;
        this.governmentIds = governmentIds;
        this.compensation = compensation;
        this.mapper = mapper;
        this.userDirectory = userDirectory;
        this.audit = audit;
        this.clock = clock;
        this.properties = properties;
    }

    @Transactional
    public EmployeeDetailResponse create(CreateEmployeeRequest request) {
        if (request.initialCompensation() != null && !CurrentUser.hasPermission(PermissionCodes.COMPENSATION_MANAGE)) {
            throw new AccessDeniedException("Recording a salary requires COMPENSATION_MANAGE");
        }
        PersonalInfo personal = normalize(request.personal());
        validateAge(personal.birthDate(), request.employment().hireDate());

        String number = resolveEmployeeNumber(request.employeeNumber());
        EmploymentInfoRequest job = request.employment();
        Position position = resolvePosition(job.positionId(), job.departmentId());
        Employee supervisor = job.supervisorId() == null ? null : load(job.supervisorId());
        EmploymentChangePolicy.validateSupervisor(null, supervisor);

        Employee employee = new Employee(number, personal, CurrentUser.idOrNull());
        EmploymentDetails details = new EmploymentDetails(employee, position.getDepartment(), position, supervisor,
                job.employmentType(), job.hireDate());
        employee.attachEmployment(details);
        List<String> idsSet = governmentIds.apply(employee, request.governmentIds());
        employees.saveAndFlush(employee);

        history.save(EmploymentHistoryEntry.snapshot(details, EmploymentChangeType.HIRED, job.hireDate(),
                null, CurrentUser.idOrNull(), clock.instant()));
        if (request.initialCompensation() != null) {
            compensation.addRate(employee, request.initialCompensation());
        }

        Map<String, Object> details2 = new LinkedHashMap<>();
        details2.put("employeeNumber", number);
        details2.put("governmentIds", idsSet);
        audit.record(AuditEvent.of("EMPLOYEE_CREATED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employee.getId())
                .details(details2));
        return mapper.detail(employee);
    }

    @Transactional(readOnly = true)
    public EmployeeDetailResponse get(UUID id) {
        return mapper.detail(loadDetailed(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<EmployeeSummaryResponse> search(String query, UUID departmentId, EmploymentStatus status,
                                                        int page, int size) {
        PageRequest request = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE),
                Sort.by("lastName", "firstName", "employeeNumber"));
        Page<Employee> result = employees.search(likePattern(query), departmentId, status, request);
        return new PageResponse<>(result.getContent().stream().map(mapper::summary).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public EmployeeDetailResponse updatePersonalInfo(UUID id, PersonalInfoRequest request) {
        Employee employee = loadDetailed(id);
        ConflictException.requireVersion(request.version(), employee.getVersion());
        PersonalInfo before = employee.personalInfo();
        PersonalInfo after = normalize(request);
        validateAge(after.birthDate(), employee.getEmployment().getHireDate());
        List<String> changed = changedFields(before, after);
        if (!changed.isEmpty()) {
            employee.updatePersonalInfo(after);
            employees.flush();
            audit.record(AuditEvent.of("EMPLOYEE_UPDATED", AuditOutcome.SUCCESS)
                    .entity("EMPLOYEE", employee.getId())
                    .details(Map.of("changedFields", changed)));
        }
        return mapper.detail(employee);
    }

    @Transactional
    public EmployeeDetailResponse updateGovernmentIds(UUID id, GovernmentIdsRequest request) {
        Employee employee = loadDetailed(id);
        List<String> changed = governmentIds.apply(employee, request);
        if (!changed.isEmpty()) {
            employees.flush();
            audit.record(AuditEvent.of("EMPLOYEE_GOVERNMENT_IDS_UPDATED", AuditOutcome.SUCCESS)
                    .entity("EMPLOYEE", employee.getId())
                    .details(Map.of("changed", changed)));
        }
        return mapper.detail(employee);
    }

    /** Full, unmasked numbers. Every call is audited. */
    @Transactional
    public GovernmentIdsResponse revealGovernmentIds(UUID id) {
        Employee employee = load(id);
        audit.record(AuditEvent.of("EMPLOYEE_GOVERNMENT_IDS_VIEWED", AuditOutcome.SUCCESS)
                .entity("EMPLOYEE", employee.getId()));
        return mapper.governmentIds(employee, false);
    }

    @Transactional(readOnly = true)
    public List<EmploymentHistoryResponse> history(UUID id) {
        load(id);
        List<EmploymentHistoryEntry> entries = history.findForEmployee(id);
        Map<UUID, String> usernames = userDirectory.usernames(entries.stream()
                .map(EmploymentHistoryEntry::getRecordedBy).toList());
        return entries.stream().map(entry -> mapper.history(entry, usernames)).toList();
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(properties.timezone()));
    }

    Employee load(UUID id) {
        return employees.findById(id).orElseThrow(() -> new NotFoundException("Employee"));
    }

    Employee loadDetailed(UUID id) {
        return employees.findDetailed(id).orElseThrow(() -> new NotFoundException("Employee"));
    }

    Position resolvePosition(UUID positionId, UUID departmentId) {
        Position position = positions.findById(positionId).orElseThrow(() -> new NotFoundException("Position"));
        if (departmentId != null && !position.getDepartment().getId().equals(departmentId)) {
            throw new BusinessRuleException("POSITION_DEPARTMENT_MISMATCH",
                    "The selected position does not belong to the selected department.");
        }
        if (!position.isActive() || !position.getDepartment().isActive()) {
            throw new BusinessRuleException("INACTIVE_POSITION", "The selected position or its department is inactive.");
        }
        return position;
    }

    private String resolveEmployeeNumber(String requested) {
        if (requested == null || requested.isBlank()) {
            return numberGenerator.next();
        }
        String number = requested.trim().toUpperCase(Locale.ROOT);
        if (employees.existsByEmployeeNumber(number)) {
            throw new ConflictException("DUPLICATE_EMPLOYEE_NUMBER", "Employee number " + number + " is already in use.");
        }
        return number;
    }

    private void validateAge(LocalDate birthDate, LocalDate hireDate) {
        if (birthDate.plusYears(MINIMUM_AGE).isAfter(hireDate)) {
            throw new BusinessRuleException("INVALID_BIRTH_DATE",
                    "The employee must be at least " + MINIMUM_AGE + " years old on the hire date.");
        }
    }

    static String likePattern(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        String escaped = query.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    static PersonalInfo normalize(PersonalInfoRequest r) {
        return new PersonalInfo(clean(r.firstName()), clean(r.middleName()), clean(r.lastName()), clean(r.suffix()),
                r.birthDate(), r.sex(), r.civilStatus(), clean(r.nationality()),
                r.email() == null || r.email().isBlank() ? null : r.email().trim().toLowerCase(Locale.ROOT),
                clean(r.mobileNumber()), clean(r.phoneNumber()), clean(r.addressLine()), clean(r.city()),
                clean(r.province()), clean(r.postalCode()));
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim().replaceAll("\\s+", " ");
    }

    private static List<String> changedFields(PersonalInfo before, PersonalInfo after) {
        List<String> changed = new ArrayList<>();
        var components = PersonalInfo.class.getRecordComponents();
        for (var component : components) {
            try {
                Object a = component.getAccessor().invoke(before);
                Object b = component.getAccessor().invoke(after);
                if (!Objects.equals(a, b)) {
                    changed.add(component.getName());
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        return changed;
    }
}
