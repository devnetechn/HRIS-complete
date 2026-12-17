package com.company.hris.desktop.services;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.company.hris.contracts.payroll.CompanyProfileRequest;
import com.company.hris.contracts.payroll.CompanyProfileResponse;
import com.company.hris.contracts.payroll.ContributionTableRequest;
import com.company.hris.contracts.payroll.ContributionTableResponse;
import com.company.hris.contracts.payroll.CreatePayrollRequest;
import com.company.hris.contracts.payroll.LoanRequest;
import com.company.hris.contracts.payroll.LoanResponse;
import com.company.hris.contracts.payroll.OvertimeApprovalRequest;
import com.company.hris.contracts.payroll.OvertimeApprovalResponse;
import com.company.hris.contracts.payroll.PayItemRequest;
import com.company.hris.contracts.payroll.PayItemResponse;
import com.company.hris.contracts.payroll.PayrollActionRequest;
import com.company.hris.contracts.payroll.PayrollApprovalEntry;
import com.company.hris.contracts.payroll.PayrollDetailResponse;
import com.company.hris.contracts.payroll.PayrollRunResponse;
import com.company.hris.contracts.payroll.PayrollSettingsRequest;
import com.company.hris.contracts.payroll.PayrollSettingsResponse;
import com.company.hris.contracts.payroll.PayrollStatus;
import com.company.hris.contracts.payroll.RunItemRequest;
import com.company.hris.contracts.payroll.RunItemResponse;
import com.company.hris.contracts.payroll.StopLoanRequest;
import com.company.hris.contracts.payroll.TaxTableRequest;
import com.company.hris.contracts.payroll.TaxTableResponse;
import com.company.hris.desktop.api.ApiClient;

import tools.jackson.core.type.TypeReference;

public class PayrollService {

    /** The workflow steps of a payroll run. */
    public enum Action {
        COMPUTE, SUBMIT, APPROVE, RETURN, FINALIZE, CANCEL
    }

    private static final TypeReference<List<PayrollRunResponse>> RUNS = new TypeReference<>() {
    };
    private static final TypeReference<List<PayrollDetailResponse>> DETAILS = new TypeReference<>() {
    };
    private static final TypeReference<List<RunItemResponse>> ITEMS = new TypeReference<>() {
    };
    private static final TypeReference<List<PayrollApprovalEntry>> APPROVALS = new TypeReference<>() {
    };
    private static final TypeReference<List<ContributionTableResponse>> CONTRIBUTIONS = new TypeReference<>() {
    };
    private static final TypeReference<List<TaxTableResponse>> TAXES = new TypeReference<>() {
    };
    private static final TypeReference<List<LoanResponse>> LOANS = new TypeReference<>() {
    };
    private static final TypeReference<List<PayItemResponse>> PAY_ITEMS = new TypeReference<>() {
    };
    private static final TypeReference<List<OvertimeApprovalResponse>> OVERTIME = new TypeReference<>() {
    };

    private final ApiClient api;

    public PayrollService(ApiClient api) {
        this.api = api;
    }

    // ----- runs

    public List<PayrollRunResponse> runs(PayrollStatus status, Integer year) {
        Map<String, Object> query = new LinkedHashMap<>();
        if (status != null) {
            query.put("status", status);
        }
        if (year != null) {
            query.put("from", LocalDate.of(year, 1, 1));
            query.put("to", LocalDate.of(year, 12, 31));
        }
        return api.get("/api/v1/payroll-runs", query, RUNS);
    }

    public PayrollRunResponse run(UUID id) {
        return api.get("/api/v1/payroll-runs/" + id, Map.of(), PayrollRunResponse.class);
    }

    public PayrollRunResponse create(CreatePayrollRequest request) {
        return api.post("/api/v1/payroll-runs", request, PayrollRunResponse.class);
    }

    public PayrollRunResponse act(UUID id, Action action, PayrollActionRequest request) {
        return api.post("/api/v1/payroll-runs/" + id + "/" + action.name().toLowerCase(), request,
                PayrollRunResponse.class);
    }

    public List<PayrollDetailResponse> register(UUID runId) {
        return api.get("/api/v1/payroll-runs/" + runId + "/details", Map.of(), DETAILS);
    }

    public PayrollDetailResponse detail(UUID runId, UUID detailId) {
        return api.get("/api/v1/payroll-runs/" + runId + "/details/" + detailId, Map.of(),
                PayrollDetailResponse.class);
    }

    public List<RunItemResponse> items(UUID runId) {
        return api.get("/api/v1/payroll-runs/" + runId + "/items", Map.of(), ITEMS);
    }

    public RunItemResponse addItem(UUID runId, RunItemRequest request) {
        return api.post("/api/v1/payroll-runs/" + runId + "/items", request, RunItemResponse.class);
    }

    public void removeItem(UUID runId, UUID itemId) {
        api.delete("/api/v1/payroll-runs/" + runId + "/items/" + itemId);
    }

    public List<PayrollApprovalEntry> approvals(UUID runId) {
        return api.get("/api/v1/payroll-runs/" + runId + "/approvals", Map.of(), APPROVALS);
    }

    /** One employee's payslip, or all of the run's when {@code employeeId} is null. */
    public byte[] payslips(UUID runId, UUID employeeId) {
        return api.download("/api/v1/payroll-runs/" + runId + "/payslips"
                + (employeeId == null ? "" : "?employeeId=" + employeeId));
    }

    // ----- setup

    public PayrollSettingsResponse settings() {
        return api.get("/api/v1/payroll/settings", Map.of(), PayrollSettingsResponse.class);
    }

    public PayrollSettingsResponse saveSettings(PayrollSettingsRequest request) {
        return api.put("/api/v1/payroll/settings", request, PayrollSettingsResponse.class);
    }

    public List<ContributionTableResponse> contributionTables() {
        return api.get("/api/v1/payroll/contribution-tables", Map.of(), CONTRIBUTIONS);
    }

    public ContributionTableResponse addContributionTable(ContributionTableRequest request) {
        return api.post("/api/v1/payroll/contribution-tables", request, ContributionTableResponse.class);
    }

    public void deleteContributionTable(UUID id) {
        api.delete("/api/v1/payroll/contribution-tables/" + id);
    }

    public List<TaxTableResponse> taxTables() {
        return api.get("/api/v1/payroll/tax-tables", Map.of(), TAXES);
    }

    public TaxTableResponse addTaxTable(TaxTableRequest request) {
        return api.post("/api/v1/payroll/tax-tables", request, TaxTableResponse.class);
    }

    public void deleteTaxTable(UUID id) {
        api.delete("/api/v1/payroll/tax-tables/" + id);
    }

    public CompanyProfileResponse company() {
        return api.get("/api/v1/company-profile", Map.of(), CompanyProfileResponse.class);
    }

    public CompanyProfileResponse saveCompany(CompanyProfileRequest request) {
        return api.put("/api/v1/company-profile", request, CompanyProfileResponse.class);
    }

    // ----- loans, recurring items, overtime

    public List<LoanResponse> loans(UUID employeeId) {
        return api.get("/api/v1/employees/" + employeeId + "/loans", Map.of(), LOANS);
    }

    public LoanResponse addLoan(UUID employeeId, LoanRequest request) {
        return api.post("/api/v1/employees/" + employeeId + "/loans", request, LoanResponse.class);
    }

    public LoanResponse stopLoan(UUID employeeId, UUID loanId, StopLoanRequest request) {
        return api.post("/api/v1/employees/" + employeeId + "/loans/" + loanId + "/stop", request,
                LoanResponse.class);
    }

    public List<PayItemResponse> payItems(UUID employeeId) {
        return api.get("/api/v1/employees/" + employeeId + "/pay-items", Map.of(), PAY_ITEMS);
    }

    public PayItemResponse savePayItem(UUID employeeId, UUID itemId, PayItemRequest request) {
        return itemId == null
                ? api.post("/api/v1/employees/" + employeeId + "/pay-items", request, PayItemResponse.class)
                : api.put("/api/v1/employees/" + employeeId + "/pay-items/" + itemId, request, PayItemResponse.class);
    }

    public void deletePayItem(UUID employeeId, UUID itemId) {
        api.delete("/api/v1/employees/" + employeeId + "/pay-items/" + itemId);
    }

    public List<OvertimeApprovalResponse> overtimeApprovals(UUID employeeId, LocalDate from, LocalDate to) {
        return api.get("/api/v1/employees/" + employeeId + "/overtime-approvals", Map.of("from", from, "to", to),
                OVERTIME);
    }

    public OvertimeApprovalResponse approveOvertime(UUID employeeId, OvertimeApprovalRequest request) {
        return api.put("/api/v1/employees/" + employeeId + "/overtime-approvals", request,
                OvertimeApprovalResponse.class);
    }

    public void revokeOvertime(UUID employeeId, LocalDate workDate) {
        api.delete("/api/v1/employees/" + employeeId + "/overtime-approvals/" + workDate);
    }
}
