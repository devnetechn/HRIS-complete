package com.company.hris.employee.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.company.hris.contracts.org.DepartmentRequest;
import com.company.hris.contracts.org.DepartmentResponse;
import com.company.hris.contracts.org.PositionRequest;
import com.company.hris.contracts.org.PositionResponse;
import com.company.hris.employee.application.OrganizationService;

@RestController
@RequestMapping("/api/v1")
public class OrganizationController {

    private final OrganizationService organization;

    public OrganizationController(OrganizationService organization) {
        this.organization = organization;
    }

    @GetMapping("/departments")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_READ', 'ORG_MANAGE')")
    public List<DepartmentResponse> departments() {
        return organization.listDepartments();
    }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_MANAGE')")
    public DepartmentResponse createDepartment(@Valid @RequestBody DepartmentRequest request) {
        return organization.createDepartment(request);
    }

    @PutMapping("/departments/{id}")
    @PreAuthorize("hasAuthority('ORG_MANAGE')")
    public DepartmentResponse updateDepartment(@PathVariable UUID id, @Valid @RequestBody DepartmentRequest request) {
        return organization.updateDepartment(id, request);
    }

    @GetMapping("/positions")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE_READ', 'ORG_MANAGE')")
    public List<PositionResponse> positions(@RequestParam(required = false) UUID departmentId) {
        return organization.listPositions(departmentId);
    }

    @PostMapping("/positions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORG_MANAGE')")
    public PositionResponse createPosition(@Valid @RequestBody PositionRequest request) {
        return organization.createPosition(request);
    }

    @PutMapping("/positions/{id}")
    @PreAuthorize("hasAuthority('ORG_MANAGE')")
    public PositionResponse updatePosition(@PathVariable UUID id, @Valid @RequestBody PositionRequest request) {
        return organization.updatePosition(id, request);
    }
}
