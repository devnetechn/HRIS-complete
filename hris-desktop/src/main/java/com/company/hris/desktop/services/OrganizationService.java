package com.company.hris.desktop.services;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.company.hris.contracts.org.DepartmentRequest;
import com.company.hris.contracts.org.DepartmentResponse;
import com.company.hris.contracts.org.PositionRequest;
import com.company.hris.contracts.org.PositionResponse;
import com.company.hris.desktop.api.ApiClient;

import tools.jackson.core.type.TypeReference;

public class OrganizationService {

    private static final TypeReference<List<DepartmentResponse>> DEPARTMENTS = new TypeReference<>() {
    };
    private static final TypeReference<List<PositionResponse>> POSITIONS = new TypeReference<>() {
    };

    private final ApiClient api;

    public OrganizationService(ApiClient api) {
        this.api = api;
    }

    public List<DepartmentResponse> departments() {
        return api.get("/api/v1/departments", Map.of(), DEPARTMENTS);
    }

    public DepartmentResponse saveDepartment(UUID id, DepartmentRequest request) {
        return id == null
                ? api.post("/api/v1/departments", request, DepartmentResponse.class)
                : api.put("/api/v1/departments/" + id, request, DepartmentResponse.class);
    }

    /** All positions, or only those of one department. */
    public List<PositionResponse> positions(UUID departmentId) {
        Map<String, Object> query = new HashMap<>();
        query.put("departmentId", departmentId);
        return api.get("/api/v1/positions", query, POSITIONS);
    }

    public PositionResponse savePosition(UUID id, PositionRequest request) {
        return id == null
                ? api.post("/api/v1/positions", request, PositionResponse.class)
                : api.put("/api/v1/positions/" + id, request, PositionResponse.class);
    }
}
