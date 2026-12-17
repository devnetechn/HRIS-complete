package com.company.hris.payroll.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.company.hris.contracts.payroll.CompanyProfileRequest;
import com.company.hris.contracts.payroll.CompanyProfileResponse;
import com.company.hris.contracts.payroll.ContributionTableRequest;
import com.company.hris.contracts.payroll.ContributionTableResponse;
import com.company.hris.contracts.payroll.LoanRequest;
import com.company.hris.contracts.payroll.LoanResponse;
import com.company.hris.contracts.payroll.PayItemRequest;
import com.company.hris.contracts.payroll.PayItemResponse;
import com.company.hris.contracts.payroll.PayrollSettingsRequest;
import com.company.hris.contracts.payroll.PayrollSettingsResponse;
import com.company.hris.contracts.payroll.StopLoanRequest;
import com.company.hris.contracts.payroll.TaxTableRequest;
import com.company.hris.contracts.payroll.TaxTableResponse;
import com.company.hris.payroll.application.EmployeePayService;
import com.company.hris.payroll.application.PayrollSettingsService;
import com.company.hris.payroll.application.PayrollTableService;

/** Payroll settings, government tables, the company profile, and employees' loans and recurring items. */
@RestController
@RequestMapping("/api/v1")
public class PayrollSetupController {

    private final PayrollSettingsService settings;
    private final PayrollTableService tables;
    private final EmployeePayService employeePay;

    public PayrollSetupController(PayrollSettingsService settings, PayrollTableService tables,
                                  EmployeePayService employeePay) {
        this.settings = settings;
        this.tables = tables;
        this.employeePay = employeePay;
    }

    // ----- settings and company profile

    @GetMapping("/payroll/settings")
    @PreAuthorize("hasAnyAuthority('PAYROLL_READ', 'PAYROLL_SETTINGS')")
    public PayrollSettingsResponse settings() {
        return settings.get();
    }

    @PutMapping("/payroll/settings")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS')")
    public PayrollSettingsResponse updateSettings(@Valid @RequestBody PayrollSettingsRequest request) {
        return settings.update(request);
    }

    @GetMapping("/company-profile")
    @PreAuthorize("isAuthenticated()")
    public CompanyProfileResponse companyProfile() {
        return settings.company();
    }

    @PutMapping("/company-profile")
    @PreAuthorize("hasAuthority('COMPANY_MANAGE')")
    public CompanyProfileResponse saveCompanyProfile(@Valid @RequestBody CompanyProfileRequest request) {
        return settings.saveCompany(request);
    }

    // ----- contribution and tax tables

    @GetMapping("/payroll/contribution-tables")
    @PreAuthorize("hasAnyAuthority('PAYROLL_READ', 'PAYROLL_SETTINGS')")
    public List<ContributionTableResponse> contributionTables() {
        return tables.contributionTables();
    }

    @PostMapping("/payroll/contribution-tables")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS')")
    public ContributionTableResponse addContributionTable(@Valid @RequestBody ContributionTableRequest request) {
        return tables.addContribution(request);
    }

    @DeleteMapping("/payroll/contribution-tables/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS')")
    public void deleteContributionTable(@PathVariable UUID id) {
        tables.deleteContribution(id);
    }

    @GetMapping("/payroll/tax-tables")
    @PreAuthorize("hasAnyAuthority('PAYROLL_READ', 'PAYROLL_SETTINGS')")
    public List<TaxTableResponse> taxTables() {
        return tables.taxTables();
    }

    @PostMapping("/payroll/tax-tables")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS')")
    public TaxTableResponse addTaxTable(@Valid @RequestBody TaxTableRequest request) {
        return tables.addTax(request);
    }

    @DeleteMapping("/payroll/tax-tables/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS')")
    public void deleteTaxTable(@PathVariable UUID id) {
        tables.deleteTax(id);
    }

    // ----- loans and recurring items

    @GetMapping("/employees/{employeeId}/loans")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public List<LoanResponse> loans(@PathVariable UUID employeeId) {
        return employeePay.loans(employeeId);
    }

    @PostMapping("/employees/{employeeId}/loans")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYROLL_PREPARE')")
    public LoanResponse addLoan(@PathVariable UUID employeeId, @Valid @RequestBody LoanRequest request) {
        return employeePay.addLoan(employeeId, request);
    }

    @PostMapping("/employees/{employeeId}/loans/{loanId}/stop")
    @PreAuthorize("hasAuthority('PAYROLL_PREPARE')")
    public LoanResponse stopLoan(@PathVariable UUID employeeId, @PathVariable UUID loanId,
                                 @Valid @RequestBody StopLoanRequest request) {
        return employeePay.stopLoan(employeeId, loanId, request);
    }

    @GetMapping("/employees/{employeeId}/pay-items")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public List<PayItemResponse> payItems(@PathVariable UUID employeeId) {
        return employeePay.payItems(employeeId);
    }

    @PostMapping("/employees/{employeeId}/pay-items")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYROLL_PREPARE')")
    public PayItemResponse addPayItem(@PathVariable UUID employeeId, @Valid @RequestBody PayItemRequest request) {
        return employeePay.addPayItem(employeeId, request);
    }

    @PutMapping("/employees/{employeeId}/pay-items/{itemId}")
    @PreAuthorize("hasAuthority('PAYROLL_PREPARE')")
    public PayItemResponse updatePayItem(@PathVariable UUID employeeId, @PathVariable UUID itemId,
                                         @Valid @RequestBody PayItemRequest request) {
        return employeePay.updatePayItem(employeeId, itemId, request);
    }

    @DeleteMapping("/employees/{employeeId}/pay-items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('PAYROLL_PREPARE')")
    public void deletePayItem(@PathVariable UUID employeeId, @PathVariable UUID itemId) {
        employeePay.deletePayItem(employeeId, itemId);
    }
}
