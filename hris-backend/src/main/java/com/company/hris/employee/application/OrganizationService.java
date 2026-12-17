package com.company.hris.employee.application;

import java.util.HashMap;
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
import com.company.hris.contracts.org.DepartmentRequest;
import com.company.hris.contracts.org.DepartmentResponse;
import com.company.hris.contracts.org.PositionRequest;
import com.company.hris.contracts.org.PositionResponse;
import com.company.hris.employee.domain.Department;
import com.company.hris.employee.domain.Position;
import com.company.hris.employee.infrastructure.DepartmentRepository;
import com.company.hris.employee.infrastructure.PositionRepository;

@Service
public class OrganizationService {

    private final DepartmentRepository departments;
    private final PositionRepository positions;
    private final AuditService audit;

    public OrganizationService(DepartmentRepository departments, PositionRepository positions, AuditService audit) {
        this.departments = departments;
        this.positions = positions;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<DepartmentResponse> listDepartments() {
        Map<UUID, Long> counts = toCounts(departments.countCurrentEmployeesByDepartment());
        return departments.findAllByOrderByNameAsc().stream()
                .map(d -> toResponse(d, counts.getOrDefault(d.getId(), 0L)))
                .toList();
    }

    @Transactional
    public DepartmentResponse createDepartment(DepartmentRequest request) {
        String code = request.code().trim().toUpperCase();
        if (departments.existsByCode(code)) {
            throw new ConflictException("DUPLICATE_DEPARTMENT", "A department with code " + code + " already exists.");
        }
        if (departments.existsByNameIgnoreCase(request.name().trim())) {
            throw new ConflictException("DUPLICATE_DEPARTMENT", "A department with this name already exists.");
        }
        Department department = departments.saveAndFlush(new Department(code, request.name(), request.description()));
        audit.record(AuditEvent.of("DEPARTMENT_CREATED", AuditOutcome.SUCCESS)
                .entity("DEPARTMENT", department.getId())
                .details(Map.of("code", department.getCode(), "name", department.getName())));
        return toResponse(department, 0);
    }

    @Transactional
    public DepartmentResponse updateDepartment(UUID id, DepartmentRequest request) {
        Department department = departments.findById(id).orElseThrow(() -> new NotFoundException("Department"));
        ConflictException.requireVersion(request.version(), department.getVersion());
        String code = request.code().trim().toUpperCase();
        if (!code.equals(department.getCode()) && departments.existsByCode(code)) {
            throw new ConflictException("DUPLICATE_DEPARTMENT", "A department with code " + code + " already exists.");
        }
        if (!request.name().trim().equalsIgnoreCase(department.getName())
                && departments.existsByNameIgnoreCase(request.name().trim())) {
            throw new ConflictException("DUPLICATE_DEPARTMENT", "A department with this name already exists.");
        }
        long current = currentEmployees(departments.countCurrentEmployeesByDepartment(), id);
        if (department.isActive() && !request.active() && current > 0) {
            throw new BusinessRuleException("DEPARTMENT_IN_USE",
                    "This department still has " + current + " employee(s). Transfer them before deactivating it.");
        }
        department.update(code, request.name(), request.description(), request.active());
        departments.flush();
        audit.record(AuditEvent.of("DEPARTMENT_UPDATED", AuditOutcome.SUCCESS)
                .entity("DEPARTMENT", department.getId())
                .details(Map.of("code", department.getCode(), "name", department.getName(),
                        "active", department.isActive())));
        return toResponse(department, current);
    }

    @Transactional(readOnly = true)
    public List<PositionResponse> listPositions(UUID departmentId) {
        Map<UUID, Long> counts = toCounts(positions.countCurrentEmployeesByPosition());
        return positions.search(departmentId).stream()
                .map(p -> toResponse(p, counts.getOrDefault(p.getId(), 0L)))
                .toList();
    }

    @Transactional
    public PositionResponse createPosition(PositionRequest request) {
        Department department = departments.findById(request.departmentId())
                .orElseThrow(() -> new NotFoundException("Department"));
        if (!department.isActive()) {
            throw new BusinessRuleException("INACTIVE_DEPARTMENT", "Positions cannot be added to an inactive department.");
        }
        if (positions.existsTitleInDepartment(department.getId(), request.title().trim(), null)) {
            throw new ConflictException("DUPLICATE_POSITION", "This department already has a position with this title.");
        }
        Position position = positions.saveAndFlush(new Position(department, request.title(), request.description()));
        audit.record(AuditEvent.of("POSITION_CREATED", AuditOutcome.SUCCESS)
                .entity("POSITION", position.getId())
                .details(Map.of("title", position.getTitle(), "department", department.getCode())));
        return toResponse(position, 0);
    }

    @Transactional
    public PositionResponse updatePosition(UUID id, PositionRequest request) {
        Position position = positions.findById(id).orElseThrow(() -> new NotFoundException("Position"));
        ConflictException.requireVersion(request.version(), position.getVersion());
        if (!position.getDepartment().getId().equals(request.departmentId())) {
            throw new BusinessRuleException("POSITION_DEPARTMENT_FIXED",
                    "A position cannot move to another department. Create a new position instead.");
        }
        if (positions.existsTitleInDepartment(request.departmentId(), request.title().trim(), id)) {
            throw new ConflictException("DUPLICATE_POSITION", "This department already has a position with this title.");
        }
        long current = currentEmployees(positions.countCurrentEmployeesByPosition(), id);
        if (position.isActive() && !request.active() && current > 0) {
            throw new BusinessRuleException("POSITION_IN_USE",
                    current + " employee(s) still hold this position. Reassign them before deactivating it.");
        }
        position.update(request.title(), request.description(), request.active());
        positions.flush();
        audit.record(AuditEvent.of("POSITION_UPDATED", AuditOutcome.SUCCESS)
                .entity("POSITION", position.getId())
                .details(Map.of("title", position.getTitle(), "active", position.isActive())));
        return toResponse(position, current);
    }

    private static DepartmentResponse toResponse(Department d, long employees) {
        return new DepartmentResponse(d.getId(), d.getCode(), d.getName(), d.getDescription(), d.isActive(),
                employees, d.getVersion());
    }

    private static PositionResponse toResponse(Position p, long employees) {
        return new PositionResponse(p.getId(), p.getDepartment().getId(), p.getDepartment().getName(), p.getTitle(),
                p.getDescription(), p.isActive(), employees, p.getVersion());
    }

    private static Map<UUID, Long> toCounts(List<Object[]> rows) {
        Map<UUID, Long> counts = new HashMap<>();
        rows.forEach(row -> counts.put((UUID) row[0], (Long) row[1]));
        return counts;
    }

    private static long currentEmployees(List<Object[]> rows, UUID id) {
        return toCounts(rows).getOrDefault(id, 0L);
    }
}
