package com.company.hris.desktop.services;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
import com.company.hris.desktop.api.ApiClient;

import tools.jackson.core.type.TypeReference;

public class LeaveService {

    /** The leave actions a user can take on a request. */
    public enum Action {
        APPROVE, REJECT, CANCEL
    }

    private static final TypeReference<List<LeaveTypeResponse>> TYPES = new TypeReference<>() {
    };
    private static final TypeReference<List<LeaveRequestResponse>> REQUESTS = new TypeReference<>() {
    };
    private static final TypeReference<List<LeaveBalanceResponse>> BALANCES = new TypeReference<>() {
    };
    private static final TypeReference<List<LeaveLedgerEntryResponse>> LEDGER = new TypeReference<>() {
    };

    private final ApiClient api;

    public LeaveService(ApiClient api) {
        this.api = api;
    }

    public List<LeaveTypeResponse> types() {
        return api.get("/api/v1/leave-types", Map.of(), TYPES);
    }

    public LeaveTypeResponse saveType(UUID id, LeaveTypeRequest request) {
        return id == null
                ? api.post("/api/v1/leave-types", request, LeaveTypeResponse.class)
                : api.put("/api/v1/leave-types/" + id, request, LeaveTypeResponse.class);
    }

    /** Any argument may be null to mean "all". */
    public List<LeaveRequestResponse> requests(LeaveStatus status, UUID employeeId, Integer year) {
        Map<String, Object> query = new LinkedHashMap<>();
        if (status != null) {
            query.put("status", status);
        }
        if (employeeId != null) {
            query.put("employeeId", employeeId);
        }
        if (year != null) {
            query.put("year", year);
        }
        return api.get("/api/v1/leave-requests", query, REQUESTS);
    }

    public LeavePreviewResponse preview(UUID employeeId, FileLeaveRequest request) {
        return api.post("/api/v1/employees/" + employeeId + "/leave-requests/preview", request,
                LeavePreviewResponse.class);
    }

    public LeaveRequestResponse file(UUID employeeId, FileLeaveRequest request) {
        return api.post("/api/v1/employees/" + employeeId + "/leave-requests", request, LeaveRequestResponse.class);
    }

    public LeaveRequestResponse act(UUID requestId, Action action, LeaveActionRequest request) {
        String path = switch (action) {
            case APPROVE -> "approve";
            case REJECT -> "reject";
            case CANCEL -> "cancel";
        };
        return api.post("/api/v1/leave-requests/" + requestId + "/" + path, request, LeaveRequestResponse.class);
    }

    public List<LeaveBalanceResponse> balances(UUID employeeId, int year) {
        return api.get("/api/v1/employees/" + employeeId + "/leave-balances", Map.of("year", year), BALANCES);
    }

    public List<LeaveLedgerEntryResponse> ledger(UUID employeeId, int year) {
        return api.get("/api/v1/employees/" + employeeId + "/leave-ledger", Map.of("year", year), LEDGER);
    }

    public LeaveLedgerEntryResponse adjust(UUID employeeId, LeaveCreditRequest request) {
        return api.post("/api/v1/employees/" + employeeId + "/leave-credits", request, LeaveLedgerEntryResponse.class);
    }

    public BulkLeaveCreditResult creditAll(BulkLeaveCreditRequest request) {
        return api.post("/api/v1/leave-credits/yearly", request, BulkLeaveCreditResult.class);
    }
}
