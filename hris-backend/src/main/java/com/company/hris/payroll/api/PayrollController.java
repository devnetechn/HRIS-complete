package com.company.hris.payroll.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.company.hris.contracts.payroll.CreatePayrollRequest;
import com.company.hris.contracts.payroll.PayrollActionRequest;
import com.company.hris.contracts.payroll.PayrollApprovalEntry;
import com.company.hris.contracts.payroll.PayrollDetailResponse;
import com.company.hris.contracts.payroll.PayrollRunResponse;
import com.company.hris.contracts.payroll.PayrollStatus;
import com.company.hris.contracts.payroll.RunItemRequest;
import com.company.hris.contracts.payroll.RunItemResponse;
import com.company.hris.payroll.application.PayrollRunService;
import com.company.hris.payroll.application.PayslipService;

/** Payroll runs, their register, one-time items, the approval workflow and payslips. */
@RestController
@RequestMapping("/api/v1/payroll-runs")
public class PayrollController {

    private final PayrollRunService runs;
    private final PayslipService payslips;

    public PayrollController(PayrollRunService runs, PayslipService payslips) {
        this.runs = runs;
        this.payslips = payslips;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public List<PayrollRunResponse> list(@RequestParam(required = false) PayrollStatus status,
                                         @RequestParam(required = false)
                                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false)
                                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return runs.list(status, from, to);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYROLL_PREPARE')")
    public PayrollRunResponse create(@Valid @RequestBody CreatePayrollRequest request) {
        return runs.create(request);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public PayrollRunResponse get(@PathVariable UUID id) {
        return runs.get(id);
    }

    @GetMapping("/{id}/details")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public List<PayrollDetailResponse> details(@PathVariable UUID id) {
        return runs.details(id);
    }

    @GetMapping("/{id}/details/{detailId}")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public PayrollDetailResponse detail(@PathVariable UUID id, @PathVariable UUID detailId) {
        return runs.detail(id, detailId);
    }

    @GetMapping("/{id}/approvals")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public List<PayrollApprovalEntry> approvals(@PathVariable UUID id) {
        return runs.approvals(id);
    }

    @GetMapping("/{id}/items")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public List<RunItemResponse> items(@PathVariable UUID id) {
        return runs.items(id);
    }

    @PostMapping("/{id}/items")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYROLL_PREPARE')")
    public RunItemResponse addItem(@PathVariable UUID id, @Valid @RequestBody RunItemRequest request) {
        return runs.addItem(id, request);
    }

    @DeleteMapping("/{id}/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('PAYROLL_PREPARE')")
    public void removeItem(@PathVariable UUID id, @PathVariable UUID itemId) {
        runs.removeItem(id, itemId);
    }

    @PostMapping("/{id}/compute")
    @PreAuthorize("hasAuthority('PAYROLL_PREPARE')")
    public PayrollRunResponse compute(@PathVariable UUID id, @Valid @RequestBody PayrollActionRequest request) {
        return runs.compute(id, request);
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('PAYROLL_PREPARE')")
    public PayrollRunResponse submit(@PathVariable UUID id, @Valid @RequestBody PayrollActionRequest request) {
        return runs.submit(id, request);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('PAYROLL_APPROVE')")
    public PayrollRunResponse approve(@PathVariable UUID id, @Valid @RequestBody PayrollActionRequest request) {
        return runs.approve(id, request);
    }

    @PostMapping("/{id}/return")
    @PreAuthorize("hasAnyAuthority('PAYROLL_PREPARE', 'PAYROLL_APPROVE')")
    public PayrollRunResponse returnToDraft(@PathVariable UUID id,
                                           @Valid @RequestBody PayrollActionRequest request) {
        return runs.returnToDraft(id, request);
    }

    @PostMapping("/{id}/finalize")
    @PreAuthorize("hasAuthority('PAYROLL_APPROVE')")
    public PayrollRunResponse finalizeRun(@PathVariable UUID id, @Valid @RequestBody PayrollActionRequest request) {
        return runs.finalizeRun(id, request);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('PAYROLL_PREPARE')")
    public PayrollRunResponse cancel(@PathVariable UUID id, @Valid @RequestBody PayrollActionRequest request) {
        return runs.cancel(id, request);
    }

    /** All payslips of the run, or one employee's with {@code employeeId}. */
    @GetMapping("/{id}/payslips")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public ResponseEntity<byte[]> payslips(@PathVariable UUID id, @RequestParam(required = false) UUID employeeId) {
        byte[] pdf = payslips.payslips(id, employeeId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("payslips-" + id + ".pdf").build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(pdf);
    }
}
