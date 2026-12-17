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

import com.company.hris.contracts.common.PageResponse;
import com.company.hris.contracts.employee.CreateEmployeeRequest;
import com.company.hris.contracts.employee.EmployeeDetailResponse;
import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.employee.EmploymentChangeRequest;
import com.company.hris.contracts.employee.EmploymentHistoryResponse;
import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.contracts.employee.GovernmentIdsRequest;
import com.company.hris.contracts.employee.GovernmentIdsResponse;
import com.company.hris.contracts.employee.PersonalInfoRequest;
import com.company.hris.employee.application.EmployeeService;
import com.company.hris.employee.application.EmploymentService;

@RestController
@RequestMapping("/api/v1/employees")
public class EmployeeController {

    private final EmployeeService employees;
    private final EmploymentService employment;

    public EmployeeController(EmployeeService employees, EmploymentService employment) {
        this.employees = employees;
        this.employment = employment;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('EMPLOYEE_READ')")
    public PageResponse<EmployeeSummaryResponse> search(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) EmploymentStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return employees.search(query, departmentId, status, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_MANAGE')")
    public EmployeeDetailResponse create(@Valid @RequestBody CreateEmployeeRequest request) {
        return employees.create(request);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('EMPLOYEE_READ')")
    public EmployeeDetailResponse get(@PathVariable UUID id) {
        return employees.get(id);
    }

    @PutMapping("/{id}/personal")
    @PreAuthorize("hasAuthority('EMPLOYEE_MANAGE')")
    public EmployeeDetailResponse updatePersonal(@PathVariable UUID id, @Valid @RequestBody PersonalInfoRequest request) {
        return employees.updatePersonalInfo(id, request);
    }

    @PutMapping("/{id}/government-ids")
    @PreAuthorize("hasAuthority('EMPLOYEE_MANAGE')")
    public EmployeeDetailResponse updateGovernmentIds(@PathVariable UUID id, @RequestBody GovernmentIdsRequest request) {
        return employees.updateGovernmentIds(id, request);
    }

    @GetMapping("/{id}/government-ids")
    @PreAuthorize("hasAuthority('EMPLOYEE_SENSITIVE_READ')")
    public GovernmentIdsResponse revealGovernmentIds(@PathVariable UUID id) {
        return employees.revealGovernmentIds(id);
    }

    @PostMapping("/{id}/employment-changes")
    @PreAuthorize("hasAuthority('EMPLOYEE_MANAGE')")
    public EmployeeDetailResponse changeEmployment(@PathVariable UUID id,
                                                   @Valid @RequestBody EmploymentChangeRequest request) {
        return employment.change(id, request);
    }

    @GetMapping("/{id}/employment-history")
    @PreAuthorize("hasAuthority('EMPLOYEE_READ')")
    public List<EmploymentHistoryResponse> history(@PathVariable UUID id) {
        return employees.history(id);
    }
}
