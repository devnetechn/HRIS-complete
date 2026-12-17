package com.company.hris.security;

import static com.company.hris.attendance.AttendanceFixtures.createEmployee;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Separation of duties: Timekeeping encodes time, Payroll prepares, Accounting approves, HR does neither.
 * No payroll run is created, so the payroll tests' dates stay untouched.
 */
class RoleSeparationIntegrationTest extends IntegrationTest {

    static final Map<String, Object> ACTION = Map.of("version", 0);

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;

    private TestApi as(String role) throws Exception {
        return TestApi.signIn(mvc, json, testUsers.create(role), TestUsers.PASSWORD);
    }

    private static Map<String, Object> punch(String time) {
        return Map.of("punchTime", time, "type", "IN", "reason", "Forgot to punch in");
    }

    @Test
    void hrCannotEditTimeOrTouchPayroll() throws Exception {
        TestApi hr = as("HR");
        String employeeId = createEmployee(hr);
        hr.get("/api/v1/employees/{id}/punches?from=2025-01-06&to=2025-01-10", employeeId).expect(200);
        hr.post("/api/v1/employees/{id}/punches", punch("2025-01-06T08:00"), employeeId).expect(403);
        hr.put("/api/v1/employees/{id}/overtime-approvals", Map.of("workDate", "2025-01-06",
                "approvedMinutes", 30, "reason", "x"), employeeId).expect(403);
        hr.upload("/api/v1/attendance/punch-imports", new MockMultipartFile("file", "punches.csv", "text/csv",
                "employee_number,date_time,type\n".getBytes(StandardCharsets.UTF_8)), Map.of()).expect(403);
        hr.get("/api/v1/payroll-runs").expect(403);
        hr.post("/api/v1/payroll-runs", Map.of("frequency", "WEEKLY", "startDate", "2040-01-02",
                "endDate", "2040-01-08", "payDate", "2040-01-09", "contributionPortion", "NONE")).expect(403);
    }

    @Test
    void timekeeperEditsTimeButHasNoPayroll() throws Exception {
        TestApi hr = as("HR");
        TestApi timekeeper = as("TIMEKEEPING");
        String employeeId = createEmployee(hr);
        timekeeper.post("/api/v1/employees/{id}/punches", punch("2025-01-06T08:00"), employeeId).expect(201);
        timekeeper.get("/api/v1/payroll-runs").expect(403);
        timekeeper.get("/api/v1/payroll/settings").expect(403);
        timekeeper.get("/api/v1/users").expect(403);
    }

    @Test
    void payrollPreparesButCannotApproveOrChangeSettings() throws Exception {
        TestApi hr = as("HR");
        TestApi payroll = as("PAYROLL");
        String employeeId = createEmployee(hr);
        String run = UUID.randomUUID().toString();
        payroll.get("/api/v1/payroll-runs").expect(200);
        payroll.post("/api/v1/payroll-runs/{id}/approve", ACTION, run).expect(403);
        payroll.post("/api/v1/payroll-runs/{id}/finalize", ACTION, run).expect(403);
        payroll.put("/api/v1/payroll/settings", currentSettings(payroll)).expect(403);
        payroll.post("/api/v1/employees/{id}/punches", punch("2025-01-07T08:00"), employeeId).expect(403);
    }

    @Test
    void accountingApprovesButCannotPrepare() throws Exception {
        TestApi accounting = as("ACCOUNTING");
        accounting.post("/api/v1/payroll-runs", Map.of("frequency", "WEEKLY", "startDate", "2040-01-02",
                "endDate", "2040-01-08", "payDate", "2040-01-09", "contributionPortion", "NONE")).expect(403);
        accounting.put("/api/v1/payroll/settings", currentSettings(accounting)).expect(200);
    }

    /** The settings as stored, made valid (the work-days factor is unset on a new database). */
    @SuppressWarnings("unchecked")
    private Map<String, Object> currentSettings(TestApi api) throws Exception {
        JsonNode settings = api.get("/api/v1/payroll/settings").expect(200).body();
        Map<String, Object> body = new java.util.HashMap<>(json.convertValue(settings, Map.class));
        if (body.get("workDaysPerYear") == null) {
            body.put("workDaysPerYear", 261);
        }
        return body;
    }
}
