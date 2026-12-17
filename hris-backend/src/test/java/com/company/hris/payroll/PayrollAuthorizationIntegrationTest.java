package com.company.hris.payroll;

import static com.company.hris.attendance.AttendanceFixtures.createEmployee;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.json.JsonMapper;

/** Who may see and change payroll. No run is created here, so the payroll test's dates stay untouched. */
class PayrollAuthorizationIntegrationTest extends IntegrationTest {

    static final Map<String, Object> ACTION = Map.of("version", 0);

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;

    @Test
    void payrollPreparesButCannotApproveOrChangeSettings() throws Exception {
        TestApi hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        TestApi payroll = TestApi.signIn(mvc, json, testUsers.create("PAYROLL"), TestUsers.PASSWORD);
        String employeeId = createEmployee(hr);
        String run = UUID.randomUUID().toString();
        payroll.get("/api/v1/payroll-runs").expect(200);
        payroll.get("/api/v1/payroll/settings").expect(200);
        payroll.get("/api/v1/payroll/tax-tables").expect(200);
        payroll.get("/api/v1/employees/{id}/loans", employeeId).expect(200);
        payroll.get("/api/v1/employees/{id}/pay-items", employeeId).expect(200);
        payroll.post("/api/v1/payroll-runs/{id}/approve", ACTION, run).expect(403);
        payroll.post("/api/v1/payroll-runs/{id}/finalize", ACTION, run).expect(403);
        payroll.put("/api/v1/payroll/settings", PayrollApiIntegrationTest.settings(0, false)).expect(403);
        payroll.post("/api/v1/payroll/contribution-tables", PayrollApiIntegrationTest.sss("2040-01-01")).expect(403);
        payroll.delete("/api/v1/payroll/contribution-tables/{id}", run).expect(403);
        payroll.put("/api/v1/company-profile", Map.of("registeredName", "x")).expect(403);
    }

    @Test
    void accountingCannotApproveOvertime() throws Exception {
        TestApi hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        TestApi accounting = TestApi.signIn(mvc, json, testUsers.create("ACCOUNTING"), TestUsers.PASSWORD);
        String employeeId = createEmployee(hr);
        accounting.get("/api/v1/employees/{id}/overtime-approvals?from=2025-01-01&to=2025-01-31", employeeId)
                .expect(200);
        accounting.put("/api/v1/employees/{id}/overtime-approvals", Map.of("workDate", "2025-01-06",
                "approvedMinutes", 30, "reason", "x"), employeeId).expect(403);
        accounting.delete("/api/v1/employees/{id}/overtime-approvals/2025-01-06", employeeId).expect(403);
    }

    @Test
    void supervisorAndEmployeeRolesHaveNoPayrollAccess() throws Exception {
        TestApi hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        String employeeId = createEmployee(hr);
        String run = UUID.randomUUID().toString();
        for (String role : new String[] {"SUPERVISOR", "EMPLOYEE"}) {
            TestApi user = TestApi.signIn(mvc, json, testUsers.create(role), TestUsers.PASSWORD);
            user.get("/api/v1/payroll-runs").expect(403);
            user.get("/api/v1/payroll-runs/{id}/details", run).expect(403);
            user.get("/api/v1/payroll-runs/{id}/payslips", run).expect(403);
            user.get("/api/v1/payroll/settings").expect(403);
            user.get("/api/v1/payroll/contribution-tables").expect(403);
            user.get("/api/v1/employees/{id}/loans", employeeId).expect(403);
            user.post("/api/v1/payroll-runs", PayrollApiIntegrationTest.period("WEEKLY", "2040-01-02", "2040-01-08",
                    "2040-01-09", "NONE")).expect(403);
        }
    }
}
