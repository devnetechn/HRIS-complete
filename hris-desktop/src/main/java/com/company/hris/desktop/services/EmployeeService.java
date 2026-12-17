package com.company.hris.desktop.services;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.company.hris.contracts.common.PageResponse;
import com.company.hris.contracts.employee.CompensationRateRequest;
import com.company.hris.contracts.employee.CompensationRateResponse;
import com.company.hris.contracts.employee.CreateEmployeeRequest;
import com.company.hris.contracts.employee.DocumentType;
import com.company.hris.contracts.employee.EmergencyContactRequest;
import com.company.hris.contracts.employee.EmergencyContactResponse;
import com.company.hris.contracts.employee.EmployeeDetailResponse;
import com.company.hris.contracts.employee.EmployeeDocumentResponse;
import com.company.hris.contracts.employee.EmployeeSummaryResponse;
import com.company.hris.contracts.employee.EmploymentChangeRequest;
import com.company.hris.contracts.employee.EmploymentHistoryResponse;
import com.company.hris.contracts.employee.EmploymentStatus;
import com.company.hris.contracts.employee.GovernmentIdsRequest;
import com.company.hris.contracts.employee.GovernmentIdsResponse;
import com.company.hris.contracts.employee.PersonalInfoRequest;
import com.company.hris.desktop.api.ApiClient;

import tools.jackson.core.type.TypeReference;

public class EmployeeService {

    private static final String BASE = "/api/v1/employees";
    private static final TypeReference<PageResponse<EmployeeSummaryResponse>> PAGE = new TypeReference<>() {
    };
    private static final TypeReference<List<EmploymentHistoryResponse>> HISTORY = new TypeReference<>() {
    };
    private static final TypeReference<List<EmergencyContactResponse>> CONTACTS = new TypeReference<>() {
    };
    private static final TypeReference<List<CompensationRateResponse>> RATES = new TypeReference<>() {
    };
    private static final TypeReference<List<EmployeeDocumentResponse>> DOCUMENTS = new TypeReference<>() {
    };

    private final ApiClient api;

    public EmployeeService(ApiClient api) {
        this.api = api;
    }

    public PageResponse<EmployeeSummaryResponse> search(String query, UUID departmentId, EmploymentStatus status,
                                                        int page, int size) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("query", query);
        params.put("departmentId", departmentId);
        params.put("status", status);
        params.put("page", page);
        params.put("size", size);
        return api.get(BASE, params, PAGE);
    }

    public EmployeeDetailResponse get(UUID id) {
        return api.get(BASE + "/" + id, Map.of(), EmployeeDetailResponse.class);
    }

    public EmployeeDetailResponse create(CreateEmployeeRequest request) {
        return api.post(BASE, request, EmployeeDetailResponse.class);
    }

    public EmployeeDetailResponse updatePersonal(UUID id, PersonalInfoRequest request) {
        return api.put(BASE + "/" + id + "/personal", request, EmployeeDetailResponse.class);
    }

    public EmployeeDetailResponse updateGovernmentIds(UUID id, GovernmentIdsRequest request) {
        return api.put(BASE + "/" + id + "/government-ids", request, EmployeeDetailResponse.class);
    }

    public GovernmentIdsResponse revealGovernmentIds(UUID id) {
        return api.get(BASE + "/" + id + "/government-ids", Map.of(), GovernmentIdsResponse.class);
    }

    public EmployeeDetailResponse changeEmployment(UUID id, EmploymentChangeRequest request) {
        return api.post(BASE + "/" + id + "/employment-changes", request, EmployeeDetailResponse.class);
    }

    public List<EmploymentHistoryResponse> history(UUID id) {
        return api.get(BASE + "/" + id + "/employment-history", Map.of(), HISTORY);
    }

    public List<EmergencyContactResponse> contacts(UUID id) {
        return api.get(BASE + "/" + id + "/emergency-contacts", Map.of(), CONTACTS);
    }

    public EmergencyContactResponse saveContact(UUID employeeId, UUID contactId, EmergencyContactRequest request) {
        String path = BASE + "/" + employeeId + "/emergency-contacts";
        return contactId == null
                ? api.post(path, request, EmergencyContactResponse.class)
                : api.put(path + "/" + contactId, request, EmergencyContactResponse.class);
    }

    public void deleteContact(UUID employeeId, UUID contactId) {
        api.delete(BASE + "/" + employeeId + "/emergency-contacts/" + contactId);
    }

    public List<CompensationRateResponse> compensation(UUID id) {
        return api.get(BASE + "/" + id + "/compensation", Map.of(), RATES);
    }

    public CompensationRateResponse addRate(UUID id, CompensationRateRequest request) {
        return api.post(BASE + "/" + id + "/compensation", request, CompensationRateResponse.class);
    }

    public List<EmployeeDocumentResponse> documents(UUID id) {
        return api.get(BASE + "/" + id + "/documents", Map.of(), DOCUMENTS);
    }

    public EmployeeDocumentResponse upload(UUID id, DocumentType type, String title, Path file) {
        return api.upload(BASE + "/" + id + "/documents", Map.of("documentType", type.name(), "title", title),
                "file", file, EmployeeDocumentResponse.class);
    }

    public byte[] download(UUID employeeId, UUID documentId) {
        return api.download(BASE + "/" + employeeId + "/documents/" + documentId + "/content");
    }

    public void deleteDocument(UUID employeeId, UUID documentId) {
        api.delete(BASE + "/" + employeeId + "/documents/" + documentId);
    }
}
