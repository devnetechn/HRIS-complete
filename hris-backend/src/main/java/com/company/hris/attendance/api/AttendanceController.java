package com.company.hris.attendance.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.company.hris.attendance.application.DtrService;
import com.company.hris.attendance.application.OvertimeService;
import com.company.hris.attendance.application.PunchImportService;
import com.company.hris.attendance.application.PunchService;
import com.company.hris.attendance.application.ScheduleService;
import com.company.hris.contracts.attendance.DtrResponse;
import com.company.hris.contracts.attendance.ManualPunchRequest;
import com.company.hris.contracts.attendance.PunchImportResult;
import com.company.hris.contracts.attendance.PunchResponse;
import com.company.hris.contracts.attendance.ScheduleAssignmentRequest;
import com.company.hris.contracts.attendance.ScheduleAssignmentResponse;
import com.company.hris.contracts.attendance.VoidPunchRequest;
import com.company.hris.contracts.payroll.OvertimeApprovalRequest;
import com.company.hris.contracts.payroll.OvertimeApprovalResponse;

@RestController
@RequestMapping("/api/v1")
public class AttendanceController {

    private final ScheduleService schedules;
    private final PunchService punches;
    private final PunchImportService imports;
    private final DtrService dtr;
    private final OvertimeService overtime;

    public AttendanceController(ScheduleService schedules, PunchService punches, PunchImportService imports,
                                DtrService dtr, OvertimeService overtime) {
        this.schedules = schedules;
        this.punches = punches;
        this.imports = imports;
        this.dtr = dtr;
        this.overtime = overtime;
    }

    @GetMapping("/employees/{employeeId}/overtime-approvals")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public List<OvertimeApprovalResponse> overtimeApprovals(
            @PathVariable UUID employeeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return overtime.list(employeeId, from, to);
    }

    @PutMapping("/employees/{employeeId}/overtime-approvals")
    @PreAuthorize("hasAuthority('OVERTIME_APPROVE')")
    public OvertimeApprovalResponse approveOvertime(@PathVariable UUID employeeId,
                                                    @Valid @RequestBody OvertimeApprovalRequest request) {
        return overtime.approve(employeeId, request);
    }

    @DeleteMapping("/employees/{employeeId}/overtime-approvals/{workDate}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('OVERTIME_APPROVE')")
    public void revokeOvertime(@PathVariable UUID employeeId,
                               @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate workDate) {
        overtime.revoke(employeeId, workDate);
    }

    @GetMapping("/employees/{employeeId}/schedules")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_READ', 'SCHEDULE_MANAGE')")
    public List<ScheduleAssignmentResponse> schedules(@PathVariable UUID employeeId) {
        return schedules.list(employeeId);
    }

    @PostMapping("/employees/{employeeId}/schedules")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public ScheduleAssignmentResponse assign(@PathVariable UUID employeeId,
                                             @Valid @RequestBody ScheduleAssignmentRequest request) {
        return schedules.assign(employeeId, request);
    }

    @GetMapping("/employees/{employeeId}/punches")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public List<PunchResponse> punches(@PathVariable UUID employeeId,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return punches.list(employeeId, from, to);
    }

    @PostMapping("/employees/{employeeId}/punches")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ATTENDANCE_MANAGE')")
    public PunchResponse addPunch(@PathVariable UUID employeeId, @Valid @RequestBody ManualPunchRequest request) {
        return punches.addManual(employeeId, request);
    }

    @PostMapping("/employees/{employeeId}/punches/{punchId}/void")
    @PreAuthorize("hasAuthority('ATTENDANCE_MANAGE')")
    public PunchResponse voidPunch(@PathVariable UUID employeeId, @PathVariable UUID punchId,
                                   @Valid @RequestBody VoidPunchRequest request) {
        return punches.voidPunch(employeeId, punchId, request.reason());
    }

    @GetMapping("/employees/{employeeId}/dtr")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public DtrResponse dtr(@PathVariable UUID employeeId,
                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return dtr.dtr(employeeId, from, to);
    }

    @PostMapping(value = "/attendance/punch-imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('ATTENDANCE_MANAGE')")
    public PunchImportResult importPunches(@RequestPart("file") MultipartFile file) {
        return imports.importFile(file);
    }
}
