package com.company.hris.desktop.services;

import java.util.LinkedHashMap;
import java.util.Map;

import com.company.hris.contracts.dashboard.DashboardResponse;
import com.company.hris.contracts.reports.ReportResponse;
import com.company.hris.desktop.api.ApiClient;

/** Reports and the dashboard. Each report is one endpoint under /api/v1/reports. */
public class ReportService {

    private final ApiClient api;

    public ReportService(ApiClient api) {
        this.api = api;
    }

    public ReportResponse preview(String report, Map<String, ?> parameters) {
        return api.get("/api/v1/reports/" + report, parameters, ReportResponse.class);
    }

    /** {@code format} is xlsx or pdf. */
    public byte[] export(String report, Map<String, ?> parameters, String format) {
        Map<String, Object> query = new LinkedHashMap<>(parameters);
        query.put("format", format);
        return api.download("/api/v1/reports/" + report, query);
    }

    public DashboardResponse dashboard() {
        return api.get("/api/v1/dashboard", Map.of(), DashboardResponse.class);
    }
}
