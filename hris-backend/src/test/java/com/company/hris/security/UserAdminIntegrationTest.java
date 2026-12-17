package com.company.hris.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class UserAdminIntegrationTest extends IntegrationTest {

    static final String NEW_PASSWORD = "Fresh-Start-Phrase-2027";

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;
    @Autowired
    JdbcTemplate jdbc;

    TestApi admin() throws Exception {
        return TestApi.signIn(mvc, json, testUsers.create("ADMIN"), TestUsers.PASSWORD);
    }

    int loginStatus(String username, String password) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("username", username, "password", password))))
                .andReturn().getResponse().getStatus();
    }

    JsonNode user(TestApi api, String username) throws Exception {
        for (JsonNode user : api.get("/api/v1/users").expect(200).body()) {
            if (user.get("username").asString().equals(username)) {
                return user;
            }
        }
        throw new AssertionError(username + " not listed");
    }

    static Map<String, Object> action(JsonNode user) {
        return Map.of("reason", "Test", "version", user.get("version").asLong());
    }

    static Map<String, Object> newUser(String username, List<String> roles) {
        Map<String, Object> request = new HashMap<>();
        request.put("username", username);
        request.put("displayName", "New " + username);
        request.put("email", username + "@example.com");
        request.put("roles", roles);
        return request;
    }

    @Test
    void newUserSignsInWithTheTemporaryPasswordAndMustChangeIt() throws Exception {
        TestApi admin = admin();
        String username = "new.hr." + System.nanoTime();
        JsonNode created = admin.post("/api/v1/users", newUser(username, List.of("hr"))).expect(201).body();
        String temporary = created.get("temporaryPassword").asString();
        assertThat(temporary).matches("[A-Za-z0-9]{4}-[A-Za-z0-9]{4}-[A-Za-z0-9]{4}-[A-Za-z0-9]{4}");
        JsonNode user = created.get("user");
        assertThat(user.get("roles").toString()).contains("HR");
        assertThat(user.get("mustChangePassword").asBoolean()).isTrue();

        assertThat(admin.post("/api/v1/users", newUser(username.toUpperCase(), List.of("HR"))).expect(422).code())
                .isEqualTo("USERNAME_TAKEN");
        assertThat(admin.post("/api/v1/users", newUser("someone.else", List.of("OWNER"))).expect(422).code())
                .isEqualTo("UNKNOWN_ROLE");
        admin.post("/api/v1/users", newUser("x", List.of("HR"))).expect(400);

        TestApi hr = TestApi.signIn(mvc, json, username, temporary);
        assertThat(hr.get("/api/v1/employees").expect(403).code()).isEqualTo("PASSWORD_CHANGE_REQUIRED");
        hr.post("/api/v1/auth/change-password", Map.of("currentPassword", temporary, "newPassword", NEW_PASSWORD))
                .expect(204);
        hr.get("/api/v1/employees").expect(200);

        // the temporary password is never written to the audit log
        String details = jdbc.queryForObject("SELECT details::text FROM audit_logs WHERE action = 'USER_CREATED' "
                + "AND details ->> 'username' = ?", String.class, username);
        assertThat(details).doesNotContain(temporary).contains("HR");
    }

    @Test
    void disablingSignsTheUserOutAndBlocksSignIn() throws Exception {
        TestApi admin = admin();
        String username = testUsers.create("HR");
        TestApi hr = TestApi.signIn(mvc, json, username, TestUsers.PASSWORD);
        hr.get("/api/v1/employees").expect(200);
        JsonNode user = user(admin, username);
        assertThat(user.get("activeSessions").asInt()).isEqualTo(1);

        JsonNode disabled = admin.post("/api/v1/users/{id}/disable", action(user), user.get("id").asString())
                .expect(200).body();
        assertThat(disabled.get("active").asBoolean()).isFalse();
        assertThat(disabled.get("activeSessions").asInt()).isZero();
        hr.get("/api/v1/employees").expect(401);
        assertThat(loginStatus(username, TestUsers.PASSWORD)).isEqualTo(401);
        // a stale version is refused
        assertThat(admin.post("/api/v1/users/{id}/enable", action(user), user.get("id").asString()).expect(409)
                .code()).isEqualTo("CONCURRENT_UPDATE");

        admin.post("/api/v1/users/{id}/enable", action(disabled), user.get("id").asString()).expect(200);
        assertThat(loginStatus(username, TestUsers.PASSWORD)).isEqualTo(200);
    }

    @Test
    void passwordResetSignsOutAndIssuesATemporaryPassword() throws Exception {
        TestApi admin = admin();
        String username = testUsers.create("ACCOUNTING");
        TestApi accounting = TestApi.signIn(mvc, json, username, TestUsers.PASSWORD);
        JsonNode user = user(admin, username);
        JsonNode reset = admin.post("/api/v1/users/{id}/reset-password", action(user), user.get("id").asString())
                .expect(200).body();
        String temporary = reset.get("temporaryPassword").asString();
        assertThat(reset.get("user").get("mustChangePassword").asBoolean()).isTrue();
        accounting.get("/api/v1/payroll-runs").expect(401);
        assertThat(loginStatus(username, TestUsers.PASSWORD)).isEqualTo(401);
        assertThat(loginStatus(username, temporary)).isEqualTo(200);
        Integer leaked = jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE details::text LIKE ?",
                Integer.class, "%" + temporary + "%");
        assertThat(leaked).isZero();
    }

    @Test
    void lockedAccountsCanBeUnlocked() throws Exception {
        TestApi admin = admin();
        String username = testUsers.create("HR");
        for (int i = 0; i < 5; i++) {
            loginStatus(username, "Wrong-Password-" + i);
        }
        assertThat(loginStatus(username, TestUsers.PASSWORD)).isEqualTo(401);
        JsonNode user = user(admin, username);
        assertThat(user.get("locked").asBoolean()).isTrue();
        JsonNode unlocked = admin.post("/api/v1/users/{id}/unlock", action(user), user.get("id").asString())
                .expect(200).body();
        assertThat(unlocked.get("locked").asBoolean()).isFalse();
        assertThat(loginStatus(username, TestUsers.PASSWORD)).isEqualTo(200);
    }

    @Test
    void administratorsCannotLockThemselvesOut() throws Exception {
        String username = testUsers.create("ADMIN");
        TestApi admin = TestApi.signIn(mvc, json, username, TestUsers.PASSWORD);
        JsonNode self = user(admin, username);
        String id = self.get("id").asString();
        assertThat(admin.post("/api/v1/users/{id}/disable", action(self), id).expect(422).code())
                .isEqualTo("CANNOT_DISABLE_SELF");
        assertThat(admin.post("/api/v1/users/{id}/reset-password", action(self), id).expect(422).code())
                .isEqualTo("USE_CHANGE_PASSWORD");
        assertThat(admin.post("/api/v1/users/{id}/sign-out", action(self), id).expect(422).code())
                .isEqualTo("CANNOT_SIGN_OUT_SELF");
        assertThat(admin.put("/api/v1/users/{id}/roles", Map.of("roles", List.of("HR"), "version",
                self.get("version").asLong()), id).expect(422).code()).isEqualTo("CANNOT_CHANGE_OWN_ADMIN");
        assertThat(admin.put("/api/v1/roles/ADMIN/permissions", Map.of("permissions", List.of("USER_READ")))
                .expect(422).code()).isEqualTo("ROLE_LOCKED");
        assertThat(admin.put("/api/v1/roles/HR/permissions", Map.of("permissions", List.of("EVERYTHING")))
                .expect(422).code()).isEqualTo("UNKNOWN_PERMISSION");
    }

    @Test
    void userAdministrationNeedsItsPermissions() throws Exception {
        String other = testUsers.create("HR");
        for (String role : List.of("HR", "ACCOUNTING", "EMPLOYEE")) {
            TestApi api = TestApi.signIn(mvc, json, testUsers.create(role), TestUsers.PASSWORD);
            api.get("/api/v1/users").expect(403);
            api.get("/api/v1/roles").expect(403);
            api.post("/api/v1/users", newUser("blocked." + System.nanoTime(), List.of("ADMIN"))).expect(403);
            api.put("/api/v1/roles/HR/permissions", Map.of("permissions", List.of())).expect(403);
        }
        TestApi admin = admin();
        JsonNode roles = admin.get("/api/v1/roles").expect(200).body();
        assertThat(roles.get(0).get("code").asString()).isEqualTo("ADMIN");
        assertThat(roles.get(0).get("editable").asBoolean()).isFalse();
        assertThat(admin.get("/api/v1/permissions").expect(200).body().size()).isGreaterThan(20);
        assertThat(user(admin, other).get("roles").toString()).contains("HR");
    }

    /**
     * Permissions are read on every request, so a role change applies at once. The SUPERVISOR role has no
     * permissions by default and no other test uses it; it is restored at the end.
     */
    @Test
    void rolePermissionsApplyImmediatelyAndCannotBeUsedToEscalate() throws Exception {
        TestApi admin = admin();
        String adminId = user(admin, admin.get("/api/v1/auth/me").expect(200).text("username")).get("id").asString();
        String supervisorName = testUsers.create("SUPERVISOR");
        TestApi supervisor = TestApi.signIn(mvc, json, supervisorName, TestUsers.PASSWORD);
        supervisor.get("/api/v1/employees").expect(403);
        try {
            admin.put("/api/v1/roles/SUPERVISOR/permissions", Map.of("permissions",
                    List.of("EMPLOYEE_READ", "USER_READ", "USER_MANAGE", "ROLE_MANAGE"))).expect(200);
            supervisor.get("/api/v1/employees").expect(200);

            // a user manager can only manage accounts within their own permissions
            JsonNode adminUser = user(supervisor, admin.get("/api/v1/auth/me").expect(200).text("username"));
            assertThat(supervisor.post("/api/v1/users/{id}/reset-password", action(adminUser), adminId)
                    .expect(422).code()).isEqualTo("EXCEEDS_OWN_PERMISSIONS");
            assertThat(supervisor.post("/api/v1/users/{id}/disable", action(adminUser), adminId)
                    .expect(422).code()).isEqualTo("EXCEEDS_OWN_PERMISSIONS");
            JsonNode self = user(supervisor, supervisorName);
            assertThat(supervisor.put("/api/v1/users/{id}/roles", Map.of("roles", List.of("SUPERVISOR", "ADMIN"),
                    "version", self.get("version").asLong()), self.get("id").asString()).expect(422).code())
                    .isEqualTo("EXCEEDS_OWN_PERMISSIONS");
            assertThat(supervisor.post("/api/v1/users", newUser("escalate." + System.nanoTime(), List.of("HR")))
                    .expect(422).code()).isEqualTo("EXCEEDS_OWN_PERMISSIONS");
            assertThat(supervisor.put("/api/v1/roles/SUPERVISOR/permissions", Map.of("permissions",
                    List.of("EMPLOYEE_READ", "USER_READ", "USER_MANAGE", "ROLE_MANAGE", "PAYROLL_APPROVE")))
                    .expect(422).code()).isEqualTo("EXCEEDS_OWN_PERMISSIONS");
            // within their own permissions is fine: the EMPLOYEE role has none
            supervisor.post("/api/v1/users", newUser("staff." + System.nanoTime(), List.of("EMPLOYEE"))).expect(201);
            Integer denied = jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'USER_ADMIN_DENIED' "
                    + "AND actor_username = ?", Integer.class, supervisorName);
            assertThat(denied).isGreaterThanOrEqualTo(5);
        } finally {
            admin.put("/api/v1/roles/SUPERVISOR/permissions", Map.of("permissions", List.of())).expect(200);
        }
        supervisor.get("/api/v1/employees").expect(403);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'ROLE_PERMISSIONS_CHANGED'",
                Integer.class)).isGreaterThanOrEqualTo(2);
    }
}
