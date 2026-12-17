package com.company.hris.leave.api;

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

import com.company.hris.contracts.leave.BulkLeaveCreditRequest;
import com.company.hris.contracts.leave.BulkLeaveCreditResult;
import com.company.hris.contracts.leave.FileLeaveRequest;
import com.company.hris.contracts.leave.LeaveActionRequest;
import com.company.hris.contracts.leave.LeaveBalanceResponse;
import com.company.hris.contracts.leave.LeaveCreditRequest;
import com.company.hris.contracts.leave.LeaveLedgerEntryResponse;
import com.company.hris.contracts.leave.LeavePreviewResponse;
import com.company.hris.contracts.leave.LeaveRequestResponse;
import com.company.hris.contracts.leave.LeaveStatus;
import com.company.hris.contracts.leave.LeaveTypeRequest;
import com.company.hris.contracts.leave.LeaveTypeResponse;
import com.company.hris.leave.application.LeaveBalanceService;
import com.company.hris.leave.application.LeaveRequestService;
import com.company.hris.leave.application.LeaveTypeService;

@RestController
@RequestMapping("/api/v1")
public class LeaveController {

    private final LeaveTypeService types;
    private final LeaveRequestService requests;
    private final LeaveBalanceService balances;

    public LeaveController(LeaveTypeService types, LeaveRequestService requests, LeaveBalanceService balances) {
        this.types = types;
        this.requests = requests;
        this.balances = balances;
    }

    // ----- leave types

    @GetMapping("/leave-types")
    @PreAuthorize("hasAnyAuthority('LEAVE_READ', 'LEAVE_FILE', 'LEAVE_MANAGE')")
    public List<LeaveTypeResponse> leaveTypes() {
        return types.list();
    }

    @PostMapping("/leave-types")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAVE_MANAGE')")
    public LeaveTypeResponse createLeaveType(@Valid @RequestBody LeaveTypeRequest request) {
        return types.create(request);
    }

    @PutMapping("/leave-types/{id}")
    @PreAuthorize("hasAuthority('LEAVE_MANAGE')")
    public LeaveTypeResponse updateLeaveType(@PathVariable UUID id, @Valid @RequestBody LeaveTypeRequest request) {
        return types.update(id, request);
    }

    // ----- leave requests

    @GetMapping("/leave-requests")
    @PreAuthorize("hasAuthority('LEAVE_READ')")
    public List<LeaveRequestResponse> search(@RequestParam(required = false) LeaveStatus status,
                                             @RequestParam(required = false) UUID employeeId,
                                             @RequestParam(required = false) Integer year) {
        return requests.search(status, employeeId, year);
    }

    @GetMapping("/leave-requests/{id}")
    @PreAuthorize("hasAuthority('LEAVE_READ')")
    public LeaveRequestResponse get(@PathVariable UUID id) {
        return requests.get(id);
    }

    @PostMapping("/employees/{employeeId}/leave-requests/preview")
    @PreAuthorize("hasAuthority('LEAVE_FILE')")
    public LeavePreviewResponse preview(@PathVariable UUID employeeId, @Valid @RequestBody FileLeaveRequest request) {
        return requests.preview(employeeId, request);
    }

    @PostMapping("/employees/{employeeId}/leave-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAVE_FILE')")
    public LeaveRequestResponse file(@PathVariable UUID employeeId, @Valid @RequestBody FileLeaveRequest request) {
        return requests.file(employeeId, request);
    }

    @PostMapping("/leave-requests/{id}/approve")
    @PreAuthorize("hasAuthority('LEAVE_APPROVE')")
    public LeaveRequestResponse approve(@PathVariable UUID id, @Valid @RequestBody LeaveActionRequest request) {
        return requests.approve(id, request);
    }

    @PostMapping("/leave-requests/{id}/reject")
    @PreAuthorize("hasAuthority('LEAVE_APPROVE')")
    public LeaveRequestResponse reject(@PathVariable UUID id, @Valid @RequestBody LeaveActionRequest request) {
        return requests.reject(id, request);
    }

    /** Pending leave: file or approve permission. Approved leave: approve permission (checked in the service). */
    @PostMapping("/leave-requests/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('LEAVE_FILE', 'LEAVE_APPROVE')")
    public LeaveRequestResponse cancel(@PathVariable UUID id, @Valid @RequestBody LeaveActionRequest request) {
        return requests.cancel(id, request);
    }

    // ----- balances and credits

    @GetMapping("/employees/{employeeId}/leave-balances")
    @PreAuthorize("hasAuthority('LEAVE_READ')")
    public List<LeaveBalanceResponse> balances(@PathVariable UUID employeeId, @RequestParam int year) {
        return balances.balances(employeeId, year);
    }

    @GetMapping("/employees/{employeeId}/leave-ledger")
    @PreAuthorize("hasAuthority('LEAVE_READ')")
    public List<LeaveLedgerEntryResponse> ledger(@PathVariable UUID employeeId, @RequestParam int year) {
        return balances.history(employeeId, year);
    }

    @PostMapping("/employees/{employeeId}/leave-credits")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAVE_MANAGE')")
    public LeaveLedgerEntryResponse adjust(@PathVariable UUID employeeId,
                                           @Valid @RequestBody LeaveCreditRequest request) {
        return balances.adjust(employeeId, request);
    }

    @PostMapping("/leave-credits/yearly")
    @PreAuthorize("hasAuthority('LEAVE_MANAGE')")
    public BulkLeaveCreditResult creditAll(@Valid @RequestBody BulkLeaveCreditRequest request) {
        return balances.creditAll(request);
    }
}
