package com.company.hris.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.company.hris.security.api.AuthController;
import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.json.JsonMapper;

/** Checks that hold for the whole API rather than for one feature. See docs/security-testing.md. */
class SecurityControlsIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mappings;

    /**
     * Every endpoint states who may call it. The sign-in endpoints are the only exception: login is public
     * and the others act only on the caller's own session.
     */
    @Test
    void everyEndpointDeclaresItsAuthorization() {
        List<String> missing = new ArrayList<>();
        int checked = 0;
        for (var entry : mappings.getHandlerMethods().entrySet()) {
            var method = entry.getValue();
            if (!method.getBeanType().getPackageName().startsWith("com.company.hris")
                    || method.getBeanType().equals(AuthController.class)) {
                continue;
            }
            checked++;
            if (!method.hasMethodAnnotation(PreAuthorize.class)) {
                missing.add(method.getBeanType().getSimpleName() + "." + method.getMethod().getName());
            }
        }
        assertThat(checked).isGreaterThan(100);
        assertThat(missing).as("endpoints without @PreAuthorize").isEmpty();
    }

    /** A role with no permissions reaches nothing but its own session and the dashboard. */
    @Test
    void aUserWithoutPermissionsIsRefusedEverywhere() throws Exception {
        TestApi employee = TestApi.signIn(mvc, json, testUsers.create("EMPLOYEE"), TestUsers.PASSWORD);
        String id = "00000000-0000-0000-0000-000000000001";
        for (String path : List.of("/api/v1/employees", "/api/v1/employees/" + id, "/api/v1/departments",
                "/api/v1/users", "/api/v1/roles", "/api/v1/audit-logs", "/api/v1/shifts",
                "/api/v1/employees/" + id + "/dtr?from=2024-01-01&to=2024-01-31", "/api/v1/leave-requests",
                "/api/v1/payroll-runs", "/api/v1/payroll/settings", "/api/v1/payroll/contribution-tables",
                "/api/v1/reports/employees", "/api/v1/reports/audit?from=2024-01-01&to=2024-01-31",
                "/api/v1/reports/payroll-expenses?year=2024")) {
            assertThat(employee.get(path).status()).as(path).isEqualTo(403);
        }
        employee.get("/api/v1/auth/me").expect(200);
        employee.get("/api/v1/dashboard").expect(200);
    }

    @Test
    void responsesCarrySecurityHeadersAndNoInternals() throws Exception {
        TestApi admin = TestApi.signIn(mvc, json, testUsers.create("ADMIN"), TestUsers.PASSWORD);
        MvcResult result = mvc.perform(MockMvcRequestBuilders.get("/api/v1/employees/not-a-uuid")
                .header("Authorization", "Bearer " + bearerOf(admin))).andReturn();
        String body = result.getResponse().getContentAsString();
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(body).doesNotContain("Exception", "at com.", "org.springframework", "SQL");
        assertThat(result.getResponse().getHeader("Content-Security-Policy")).contains("default-src 'none'");
        assertThat(result.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(result.getResponse().getHeader("X-Frame-Options")).isEqualTo("DENY");

        // a malformed body is refused without echoing parser details
        MvcResult bad = mvc.perform(MockMvcRequestBuilders.post("/api/v1/users")
                .header("Authorization", "Bearer " + bearerOf(admin)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\": ")).andReturn();
        assertThat(bad.getResponse().getStatus()).isEqualTo(400);
        assertThat(bad.getResponse().getContentAsString()).doesNotContain("Exception", "tools.jackson");
    }

    @Test
    void forgedAndMalformedTokensAreRejected() throws Exception {
        for (String token : Set.of("", "abc", "Bearer", "x".repeat(4000), "' OR '1'='1",
                "eyJhbGciOiJub25lIn0.eyJzdWIiOiJhZG1pbiJ9.")) {
            int status = mvc.perform(MockMvcRequestBuilders.get("/api/v1/employees")
                    .header("Authorization", "Bearer " + token)).andReturn().getResponse().getStatus();
            assertThat(status).as(token).isEqualTo(401);
        }
        int status = mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", "admin' --", "password", "' OR 1=1 --"))))
                .andReturn().getResponse().getStatus();
        assertThat(status).isEqualTo(401);
    }

    private static String bearerOf(TestApi api) throws Exception {
        var field = TestApi.class.getDeclaredField("token");
        field.setAccessible(true);
        return (String) field.get(api);
    }
}
