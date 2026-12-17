package com.company.hris.desktop.services;

import java.util.LinkedHashMap;
import java.util.Map;

import com.company.hris.contracts.common.AuditLogEntryResponse;
import com.company.hris.contracts.common.PageResponse;
import com.company.hris.desktop.api.ApiClient;

import tools.jackson.core.type.TypeReference;

public class AuditLogService {

    private static final TypeReference<PageResponse<AuditLogEntryResponse>> PAGE_TYPE = new TypeReference<>() {
    };

    private final ApiClient api;

    public AuditLogService(ApiClient api) {
        this.api = api;
    }

    public PageResponse<AuditLogEntryResponse> search(String action, String actor, int page, int size) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("action", action);
        query.put("actor", actor);
        query.put("page", page);
        query.put("size", size);
        return api.get("/api/v1/audit-logs", query, PAGE_TYPE);
    }
}
