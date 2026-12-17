package com.company.hris.employee;

import static com.company.hris.employee.EmployeeFixtures.createDepartment;
import static com.company.hris.employee.EmployeeFixtures.createPosition;
import static com.company.hris.employee.EmployeeFixtures.employeeRequest;
import static com.company.hris.employee.EmployeeFixtures.rate;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.json.JsonMapper;

class EmployeeAuthorizationIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;

    String employeeId;
    String departmentId;
    String positionId;

    @BeforeEach
    void setUp() throws Exception {
        TestApi hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        departmentId = createDepartment(hr);
        positionId = createPosition(hr, departmentId, "Analyst");
        employeeId = hr.post("/api/v1/employees", employeeRequest(departmentId, positionId, "Mendoza")).expect(201).text("id");
    }

    @Test
    void employeeAndSupervisorRolesCannotReadEmployeeRecords() throws Exception {
        for (String role : new String[] {"EMPLOYEE", "SUPERVISOR"}) {
            TestApi api = as(role);
            assertThat(api.get("/api/v1/employees").expect(403).code()).isEqualTo("ACCESS_DENIED");
            api.get("/api/v1/employees/{id}", employeeId).expect(403);
            api.get("/api/v1/employees/{id}/compensation", employeeId).expect(403);
            api.get("/api/v1/departments").expect(403);
        }
    }

    @Test
    void accountingCanReadPayRelevantDataButNotChangeRecords() throws Exception {
        TestApi accounting = as("ACCOUNTING");
        accounting.get("/api/v1/employees").expect(200);
        accounting.get("/api/v1/employees/{id}", employeeId).expect(200);
        accounting.get("/api/v1/employees/{id}/government-ids", employeeId).expect(200);
        accounting.get("/api/v1/employees/{id}/compensation", employeeId).expect(200);

        accounting.post("/api/v1/employees", employeeRequest(departmentId, positionId, "Blocked")).expect(403);
        accounting.post("/api/v1/employees/{id}/compensation", rate("30000.00", "2025-01-01"), employeeId).expect(403);
        accounting.get("/api/v1/employees/{id}/documents", employeeId).expect(403);
        accounting.post("/api/v1/departments", Map.of("code", "NOPE", "name", "Nope", "active", true)).expect(403);
    }

    @Test
    void creatingWithSalaryRequiresCompensationPermission() throws Exception {
        Map<String, Object> request = employeeRequest(departmentId, positionId, "Pascual");
        request.put("initialCompensation", rate("25000.00", "2024-01-08"));
        as("HR").post("/api/v1/employees", request).expect(201);
    }

    private TestApi as(String role) throws Exception {
        return TestApi.signIn(mvc, json, testUsers.create(role), TestUsers.PASSWORD);
    }
}
