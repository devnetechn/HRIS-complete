package com.company.hris.leave;

import static com.company.hris.attendance.AttendanceFixtures.createEmployee;
import static com.company.hris.attendance.AttendanceFixtures.unique;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.json.JsonMapper;

class LeaveAuthorizationIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;

    @Test
    void accountingReadsButCannotFileDecideOrCredit() throws Exception {
        TestApi hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        TestApi accounting = TestApi.signIn(mvc, json, testUsers.create("ACCOUNTING"), TestUsers.PASSWORD);
        String employeeId = createEmployee(hr);
        String typeId = hr.post("/api/v1/leave-types", LeaveApiIntegrationTest.leaveType(unique("A"), true, true,
                "WORK_DAYS", false)).expect(201).text("id");

        accounting.get("/api/v1/leave-types").expect(200);
        accounting.get("/api/v1/leave-requests?status=PENDING").expect(200);
        accounting.get("/api/v1/employees/{id}/leave-balances?year=2025", employeeId).expect(200);
        accounting.get("/api/v1/employees/{id}/leave-ledger?year=2025", employeeId).expect(200);
        accounting.post("/api/v1/leave-types", LeaveApiIntegrationTest.leaveType(unique("B"), true, true,
                "WORK_DAYS", false)).expect(403);
        accounting.post("/api/v1/employees/{id}/leave-requests", Map.of("leaveTypeId", typeId,
                "startDate", "2025-03-03", "endDate", "2025-03-03", "halfDay", false, "reason", "x"), employeeId)
                .expect(403);
        accounting.post("/api/v1/employees/{id}/leave-credits", Map.of("leaveTypeId", typeId, "year", 2025,
                "days", 5, "reason", "x"), employeeId).expect(403);
        accounting.post("/api/v1/leave-credits/yearly", Map.of("leaveTypeId", typeId, "year", 2025, "days", 5,
                "reason", "x")).expect(403);
    }

    @Test
    void supervisorAndEmployeeRolesHaveNoLeaveAccessYet() throws Exception {
        TestApi hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        String employeeId = createEmployee(hr);
        for (String role : new String[] {"SUPERVISOR", "EMPLOYEE"}) {
            TestApi user = TestApi.signIn(mvc, json, testUsers.create(role), TestUsers.PASSWORD);
            user.get("/api/v1/leave-types").expect(403);
            user.get("/api/v1/leave-requests").expect(403);
            user.get("/api/v1/employees/{id}/leave-balances?year=2025", employeeId).expect(403);
        }
    }
}
