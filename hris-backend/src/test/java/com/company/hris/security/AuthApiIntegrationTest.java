package com.company.hris.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.company.hris.security.domain.UserAccount;
import com.company.hris.security.infrastructure.UserAccountRepository;
import com.company.hris.support.IntegrationTest;
import com.company.hris.support.MutableClock;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class AuthApiIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;
    @Autowired
    MutableClock clock;
    @Autowired
    UserAccountRepository users;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void bootstrapAdministratorExistsAndMustChangePassword() throws Exception {
        UserAccount admin = users.findByUsername(BOOTSTRAP_ADMIN).orElseThrow();
        assertThat(admin.isMustChangePassword()).isTrue();
        assertThat(admin.getPasswordHash()).startsWith("$2").doesNotContain(BOOTSTRAP_PASSWORD);

        String token = login(BOOTSTRAP_ADMIN, BOOTSTRAP_PASSWORD);
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordChangeRequired").value(true))
                .andExpect(jsonPath("$.roles[0]").value("ADMIN"));
        mvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(token)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
    }

    @Test
    void loginReturnsTokenAndCurrentUser() throws Exception {
        String username = testUsers.create("HR");
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", TestUsers.PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value(username))
                .andExpect(jsonPath("$.user.roles[0]").value("HR"))
                .andExpect(jsonPath("$.user.passwordChangeRequired").value(false))
                .andReturn();
        String token = json.readTree(result.getResponse().getContentAsString()).get("accessToken").asString();
        assertThat(token).hasSize(43);
    }

    @Test
    void usernameIsCaseInsensitive() throws Exception {
        String username = testUsers.create("HR");
        login(username.toUpperCase(), TestUsers.PASSWORD);
    }

    @Test
    void wrongPasswordAndUnknownUserGetTheSameResponse() throws Exception {
        String username = testUsers.create("HR");
        JsonNode wrongPassword = loginFailure(username, "Not-The-Password-1");
        JsonNode unknownUser = loginFailure("no.such.user", "Not-The-Password-1");
        assertThat(wrongPassword.get("code").asString()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(unknownUser.get("detail").asString()).isEqualTo(wrongPassword.get("detail").asString());
    }

    @Test
    void accountLocksAfterRepeatedFailuresAndUnlocksAfterDuration() throws Exception {
        String username = testUsers.create("HR");
        for (int attempt = 0; attempt < 5; attempt++) {
            loginFailure(username, "Wrong-Password-" + attempt);
        }
        loginFailure(username, TestUsers.PASSWORD);

        clock.advance(Duration.ofMinutes(16));
        login(username, TestUsers.PASSWORD);
    }

    @Test
    void successfulLoginResetsFailedAttemptCounter() throws Exception {
        String username = testUsers.create("HR");
        for (int attempt = 0; attempt < 4; attempt++) {
            loginFailure(username, "Wrong-Password-" + attempt);
        }
        login(username, TestUsers.PASSWORD);
        for (int attempt = 0; attempt < 4; attempt++) {
            loginFailure(username, "Wrong-Password-" + attempt);
        }
        login(username, TestUsers.PASSWORD);
    }

    @Test
    void requestsWithoutValidTokenAreRejected() throws Exception {
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer("A".repeat(43))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesToken() throws Exception {
        String token = login(testUsers.create("HR"), TestUsers.PASSWORD);
        mvc.perform(post("/api/v1/auth/logout").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void idleSessionExpires() throws Exception {
        String token = login(testUsers.create("HR"), TestUsers.PASSWORD);
        clock.advance(Duration.ofMinutes(29));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(token))).andExpect(status().isOk());
        clock.advance(Duration.ofMinutes(31));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sessionExpiresAtAbsoluteLimitEvenWhenActive() throws Exception {
        String token = login(testUsers.create("HR"), TestUsers.PASSWORD);
        for (int i = 0; i < 25; i++) {
            clock.advance(Duration.ofMinutes(29));
            mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(token)));
        }
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void changePasswordRevokesOtherSessionsAndClearsRequirement() throws Exception {
        String username = testUsers.create("HR", true);
        String first = login(username, TestUsers.PASSWORD);
        String second = login(username, TestUsers.PASSWORD);

        mvc.perform(post("/api/v1/auth/change-password").header("Authorization", bearer(second))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "currentPassword", TestUsers.PASSWORD,
                                "newPassword", "A-Brand-New-Phrase-77"))))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(first)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordChangeRequired").value(false));
        loginFailure(username, TestUsers.PASSWORD);
        login(username, "A-Brand-New-Phrase-77");
    }

    @Test
    void changePasswordRejectsWeakPasswordAndWrongCurrentPassword() throws Exception {
        String token = login(testUsers.create("HR"), TestUsers.PASSWORD);
        mvc.perform(post("/api/v1/auth/change-password").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "currentPassword", TestUsers.PASSWORD, "newPassword", "short1"))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PASSWORD_POLICY"));
        mvc.perform(post("/api/v1/auth/change-password").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "currentPassword", "Wrong-Current-Pass-1", "newPassword", "A-Brand-New-Phrase-77"))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INCORRECT"));
    }

    @Test
    void invalidLoginPayloadIsRejectedWithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    @Test
    void responsesCarryCorrelationId() throws Exception {
        mvc.perform(get("/api/v1/auth/me").header("X-Correlation-Id", "test-correlation-0001"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.correlationId").value("test-correlation-0001"));
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("accessToken").asString();
    }

    private JsonNode loginFailure(String username, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isUnauthorized())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    static String bearer(String token) {
        return "Bearer " + token;
    }
}
