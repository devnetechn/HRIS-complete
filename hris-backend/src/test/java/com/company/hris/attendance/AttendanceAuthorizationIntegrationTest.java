package com.company.hris.attendance;

import static com.company.hris.attendance.AttendanceFixtures.createEmployee;
import static com.company.hris.attendance.AttendanceFixtures.dayShift;
import static com.company.hris.attendance.AttendanceFixtures.unique;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.json.JsonMapper;

class AttendanceAuthorizationIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;

    @Test
    void accountingReadsButCannotChangeAttendance() throws Exception {
        TestApi hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        TestApi accounting = TestApi.signIn(mvc, json, testUsers.create("ACCOUNTING"), TestUsers.PASSWORD);
        String employeeId = createEmployee(hr);

        accounting.get("/api/v1/employees/{id}/dtr?from=2025-01-06&to=2025-01-10", employeeId).expect(200);
        accounting.get("/api/v1/employees/{id}/punches?from=2025-01-06&to=2025-01-10", employeeId).expect(200);
        accounting.get("/api/v1/shifts").expect(200);
        accounting.get("/api/v1/holidays?year=2025").expect(200);
        accounting.post("/api/v1/employees/{id}/punches", Map.of("punchTime", "2025-01-06T08:00", "type", "IN",
                "reason", "x"), employeeId).expect(403);
        accounting.post("/api/v1/shifts", dayShift(unique("ACC"))).expect(403);
        accounting.post("/api/v1/holidays", Map.of("date", "2031-01-01", "name", "x", "type", "REGULAR")).expect(403);
    }

    @Test
    void supervisorAndEmployeeRolesHaveNoAttendanceAccessYet() throws Exception {
        TestApi hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        String employeeId = createEmployee(hr);
        for (String role : new String[] {"SUPERVISOR", "EMPLOYEE"}) {
            TestApi user = TestApi.signIn(mvc, json, testUsers.create(role), TestUsers.PASSWORD);
            user.get("/api/v1/employees/{id}/dtr?from=2025-01-06&to=2025-01-10", employeeId).expect(403);
            user.get("/api/v1/shifts").expect(403);
        }
    }
}
