package com.company.hris.audit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.json.JsonMapper;

class AuditLogAuthorizationIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;

    @Test
    void rolesWithoutAuditPermissionAreDenied() throws Exception {
        for (String role : new String[] {"EMPLOYEE", "HR", "ACCOUNTING", "SUPERVISOR"}) {
            String token = login(testUsers.create(role));
            mvc.perform(get("/api/v1/audit-logs").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
    }

    @Test
    void administratorCanSearchLoginEvents() throws Exception {
        String admin = testUsers.create("ADMIN");
        String token = login(admin);
        mvc.perform(get("/api/v1/audit-logs")
                        .param("action", "AUTH_LOGIN")
                        .param("actor", admin)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].action").value("AUTH_LOGIN"))
                .andExpect(jsonPath("$.items[0].actorUsername").value(admin))
                .andExpect(jsonPath("$.items[0].outcome").value("SUCCESS"));
    }

    @Test
    void failedLoginsAreAuditedWithoutPasswords() throws Exception {
        String target = testUsers.create("HR");
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", target, "password", "Secret-Guess-123"))))
                .andExpect(status().isUnauthorized());

        String token = login(testUsers.create("ADMIN"));
        String body = mvc.perform(get("/api/v1/audit-logs")
                        .param("actor", target)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].outcome").value("FAILURE"))
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(body).contains("BAD_PASSWORD").doesNotContain("Secret-Guess-123");
    }

    private String login(String username) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", TestUsers.PASSWORD))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("accessToken").asString();
    }
}
