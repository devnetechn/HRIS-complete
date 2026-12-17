package com.company.hris.employee;

import static com.company.hris.employee.EmployeeFixtures.createDepartment;
import static com.company.hris.employee.EmployeeFixtures.createPosition;
import static com.company.hris.employee.EmployeeFixtures.employeeRequest;
import static com.company.hris.employee.EmployeeFixtures.randomDigits;
import static com.company.hris.employee.EmployeeFixtures.rate;
import static com.company.hris.employee.EmployeeFixtures.today;
import static com.company.hris.employee.EmployeeFixtures.unique;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestApi.Response;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class EmployeeApiIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;
    @Autowired
    JdbcTemplate jdbc;

    TestApi hr;
    String departmentId;
    String clerkId;
    String leadId;

    @BeforeEach
    void setUp() throws Exception {
        hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        departmentId = createDepartment(hr);
        clerkId = createPosition(hr, departmentId, "Clerk");
        leadId = createPosition(hr, departmentId, "Team Lead");
    }

    @Test
    void createsEmployeeWithGeneratedNumberHireHistoryAndMaskedIds() throws Exception {
        String sss = randomDigits(10);
        Map<String, Object> request = employeeRequest(departmentId, clerkId, "Reyes");
        request.put("governmentIds", Map.of("sss", sss.substring(0, 2) + "-" + sss.substring(2, 9) + "-" + sss.substring(9)));

        JsonNode created = hr.post("/api/v1/employees", request).expect(201).body();
        assertThat(created.get("employeeNumber").asString()).matches("EMP-\\d{5,}");
        assertThat(created.get("fullName").asString()).isEqualTo("Reyes, Maria S.");
        assertThat(created.at("/employment/employmentStatus").asString()).isEqualTo("ACTIVE");
        assertThat(created.at("/employment/positionTitle").asString()).isEqualTo("Clerk");
        assertThat(created.at("/governmentIds/masked").asBoolean()).isTrue();
        assertThat(created.at("/governmentIds/sss").asString()).startsWith("••-").endsWith(sss.substring(6, 9) + "-" + sss.substring(9));

        String id = created.get("id").asString();
        JsonNode history = hr.get("/api/v1/employees/{id}/employment-history", id).expect(200).body();
        assertThat(history).hasSize(1);
        assertThat(history.get(0).get("changeType").asString()).isEqualTo("HIRED");
        assertThat(history.get(0).get("effectiveDate").asString()).isEqualTo("2024-01-08");
    }

    @Test
    void governmentIdsAreEncryptedAtRestAndRevealIsAudited() throws Exception {
        String sss = randomDigits(10);
        String tin = randomDigits(9);
        Map<String, Object> request = employeeRequest(departmentId, clerkId, "Garcia");
        request.put("governmentIds", Map.of("sss", sss, "tin", tin));
        String id = hr.post("/api/v1/employees", request).expect(201).text("id");

        Map<String, Object> row = jdbc.queryForMap("select sss_encrypted, tin_encrypted from employees where id = ?::uuid", id);
        assertThat(row.get("sss_encrypted").toString()).startsWith("v1:").doesNotContain(sss);
        assertThat(row.get("tin_encrypted").toString()).doesNotContain(tin);

        JsonNode revealed = hr.get("/api/v1/employees/{id}/government-ids", id).expect(200).body();
        assertThat(revealed.get("masked").asBoolean()).isFalse();
        assertThat(revealed.get("sss").asString().replace("-", "")).isEqualTo(sss);

        Integer views = jdbc.queryForObject("""
                select count(*) from audit_logs where action = 'EMPLOYEE_GOVERNMENT_IDS_VIEWED' and entity_id = ?
                """, Integer.class, id);
        assertThat(views).isEqualTo(1);
        Integer leaks = jdbc.queryForObject("select count(*) from audit_logs where details::text like ?",
                Integer.class, "%" + sss + "%");
        assertThat(leaks).isZero();
    }

    @Test
    void rejectsDuplicateGovernmentIdsAndEmployeeNumbers() throws Exception {
        String sss = randomDigits(10);
        Map<String, Object> first = employeeRequest(departmentId, clerkId, "Lim");
        String number = unique("X");
        first.put("employeeNumber", number.toLowerCase());
        first.put("governmentIds", Map.of("sss", sss));
        JsonNode created = hr.post("/api/v1/employees", first).expect(201).body();
        assertThat(created.get("employeeNumber").asString()).isEqualTo(number.toUpperCase());

        Map<String, Object> sameSss = employeeRequest(departmentId, clerkId, "Tan");
        sameSss.put("governmentIds", Map.of("sss", sss));
        assertThat(hr.post("/api/v1/employees", sameSss).expect(409).code()).isEqualTo("DUPLICATE_GOVERNMENT_ID");

        Map<String, Object> sameNumber = employeeRequest(departmentId, clerkId, "Tan");
        sameNumber.put("employeeNumber", number);
        assertThat(hr.post("/api/v1/employees", sameNumber).expect(409).code()).isEqualTo("DUPLICATE_EMPLOYEE_NUMBER");

        Map<String, Object> badSss = employeeRequest(departmentId, clerkId, "Tan");
        badSss.put("governmentIds", Map.of("sss", "12-345"));
        assertThat(hr.post("/api/v1/employees", badSss).expect(422).code()).isEqualTo("INVALID_GOVERNMENT_ID");
    }

    @Test
    void validatesRequestAndOrganization() throws Exception {
        Map<String, Object> missingName = employeeRequest(departmentId, clerkId, "");
        assertThat(hr.post("/api/v1/employees", missingName).expect(400).code()).isEqualTo("VALIDATION_FAILED");

        String otherDepartment = createDepartment(hr);
        Map<String, Object> mismatch = employeeRequest(otherDepartment, clerkId, "Cruz");
        assertThat(hr.post("/api/v1/employees", mismatch).expect(422).code()).isEqualTo("POSITION_DEPARTMENT_MISMATCH");

        Map<String, Object> tooYoung = employeeRequest(departmentId, clerkId, "Cruz");
        @SuppressWarnings("unchecked")
        Map<String, Object> personal = (Map<String, Object>) tooYoung.get("personal");
        personal.put("birthDate", "2015-01-01");
        assertThat(hr.post("/api/v1/employees", tooYoung).expect(422).code()).isEqualTo("INVALID_BIRTH_DATE");
    }

    @Test
    void searchFindsByNameNumberDepartmentAndStatus() throws Exception {
        String lastName = unique("Zamora");
        String id = hr.post("/api/v1/employees", employeeRequest(departmentId, clerkId, lastName)).expect(201).text("id");
        String number = hr.get("/api/v1/employees/{id}", id).expect(200).text("employeeNumber");

        assertThat(searchIds("query=" + lastName.toLowerCase())).containsExactly(id);
        assertThat(searchIds("query=" + number)).containsExactly(id);
        assertThat(searchIds("query=maria " + lastName)).containsExactly(id);
        assertThat(searchIds("departmentId=" + departmentId)).contains(id);
        assertThat(searchIds("departmentId=" + departmentId + "&status=RESIGNED")).doesNotContain(id);
        // LIKE wildcards are matched literally, not as "everything".
        assertThat(searchIds("query=%")).doesNotContain(id);
        assertThat(searchIds("query=_")).doesNotContain(id);
    }

    @Test
    void staleVersionIsRejected() throws Exception {
        JsonNode created = hr.post("/api/v1/employees", employeeRequest(departmentId, clerkId, "Navarro")).expect(201).body();
        String id = created.get("id").asString();
        Map<String, Object> personal = EmployeeFixtures.personal("Navarro-Santos");
        personal.put("version", created.get("version").asLong());
        JsonNode updated = hr.put("/api/v1/employees/{id}/personal", personal, id).expect(200).body();
        assertThat(updated.get("lastName").asString()).isEqualTo("Navarro-Santos");

        assertThat(hr.put("/api/v1/employees/{id}/personal", personal, id).expect(409).code()).isEqualTo("CONCURRENT_UPDATE");
    }

    @Test
    void employmentChangesAppendHistoryAndEnforceRules() throws Exception {
        JsonNode created = hr.post("/api/v1/employees", employeeRequest(departmentId, clerkId, "Aquino")).expect(201).body();
        String id = created.get("id").asString();
        long version = created.get("version").asLong();

        JsonNode promoted = hr.post("/api/v1/employees/{id}/employment-changes",
                change("PROMOTION", "2025-06-01", Map.of("positionId", leadId), version), id).expect(200).body();
        assertThat(promoted.at("/employment/positionTitle").asString()).isEqualTo("Team Lead");
        version = promoted.get("version").asLong();

        Response noReason = hr.post("/api/v1/employees/{id}/employment-changes",
                change("SEPARATION", today().toString(), Map.of("employmentStatus", "RESIGNED"), version), id);
        assertThat(noReason.expect(422).code()).isEqualTo("REMARKS_REQUIRED");

        Response future = hr.post("/api/v1/employees/{id}/employment-changes",
                change("REGULARIZATION", today().plusDays(1).toString(), Map.of(), version), id);
        assertThat(future.expect(422).code()).isEqualTo("INVALID_DATE");

        JsonNode separated = hr.post("/api/v1/employees/{id}/employment-changes",
                change("SEPARATION", today().toString(),
                        Map.of("employmentStatus", "RESIGNED", "remarks", "Relocating"), version), id).expect(200).body();
        assertThat(separated.at("/employment/employmentStatus").asString()).isEqualTo("RESIGNED");
        assertThat(separated.at("/employment/separationDate").asString()).isEqualTo(today().toString());

        Response transfer = hr.post("/api/v1/employees/{id}/employment-changes",
                change("TRANSFER", today().toString(), Map.of("positionId", clerkId), separated.get("version").asLong()), id);
        assertThat(transfer.expect(422).code()).isEqualTo("EMPLOYEE_SEPARATED");

        Response stale = hr.post("/api/v1/employees/{id}/employment-changes",
                change("REGULARIZATION", today().toString(), Map.of(), version), id);
        assertThat(stale.expect(409).code()).isEqualTo("CONCURRENT_UPDATE");

        JsonNode history = hr.get("/api/v1/employees/{id}/employment-history", id).expect(200).body();
        assertThat(history).extracting(entry -> entry.get("changeType").asString())
                .containsExactly("SEPARATION", "PROMOTION", "HIRED");

        assertThatThrownBy(() -> jdbc.update("update employment_history set remarks = 'edited' where employee_id = ?::uuid", id))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void compensationClosesPreviousRateAndIsImmutable() throws Exception {
        Map<String, Object> request = employeeRequest(departmentId, clerkId, "Bautista");
        request.put("initialCompensation", rate("18000.00", "2024-01-08"));
        String id = hr.post("/api/v1/employees", request).expect(201).text("id");

        hr.post("/api/v1/employees/{id}/compensation", rate("21500.50", "2025-01-01"), id).expect(201);
        JsonNode rates = hr.get("/api/v1/employees/{id}/compensation", id).expect(200).body();
        assertThat(rates).hasSize(2);
        assertThat(rates.get(0).get("amount").decimalValue()).isEqualByComparingTo("21500.50");
        assertThat(rates.get(0).get("effectiveTo").isNull()).isTrue();
        assertThat(rates.get(1).get("effectiveTo").asString()).isEqualTo("2024-12-31");

        assertThat(hr.post("/api/v1/employees/{id}/compensation", rate("22000.00", "2024-06-01"), id)
                .expect(422).code()).isEqualTo("INVALID_DATE");
        assertThat(hr.post("/api/v1/employees/{id}/compensation", rate("22000.00", "2020-01-01"), id)
                .expect(422).code()).isEqualTo("INVALID_DATE");
        assertThat(hr.post("/api/v1/employees/{id}/compensation",
                Map.of("rateType", "MONTHLY", "amount", "-5", "effectiveFrom", "2026-01-01", "reason", "x"), id)
                .expect(400).code()).isEqualTo("VALIDATION_FAILED");

        assertThatThrownBy(() -> jdbc.update("update compensation_rates set amount = 1 where employee_id = ?::uuid", id))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.update("delete from compensation_rates where employee_id = ?::uuid", id))
                .isInstanceOf(DataAccessException.class);
        Integer leaks = jdbc.queryForObject("select count(*) from audit_logs where details::text like '%21500%'", Integer.class);
        assertThat(leaks).isZero();
    }

    @Test
    void documentsAreEncryptedAndRoundTrip() throws Exception {
        String id = hr.post("/api/v1/employees", employeeRequest(departmentId, clerkId, "Villanueva")).expect(201).text("id");
        byte[] pdf = "%PDF-1.7\nEmployment contract of Villanueva".getBytes(StandardCharsets.US_ASCII);

        JsonNode uploaded = hr.upload("/api/v1/employees/{id}/documents",
                new MockMultipartFile("file", "C:\\Users\\hr\\contract.pdf", "application/pdf", pdf),
                Map.of("documentType", "CONTRACT", "title", "Employment contract"), id).expect(201).body();
        assertThat(uploaded.get("fileName").asString()).isEqualTo("contract.pdf");
        assertThat(uploaded.get("sizeBytes").asLong()).isEqualTo(pdf.length);
        String documentId = uploaded.get("id").asString();

        byte[] stored = jdbc.queryForObject("select encrypted_content from employee_document_contents where document_id = ?::uuid",
                byte[].class, documentId);
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("Villanueva");

        Response download = hr.get("/api/v1/employees/{id}/documents/{doc}/content", id, documentId).expect(200);
        assertThat(download.bytes()).isEqualTo(pdf);

        Response fake = hr.upload("/api/v1/employees/{id}/documents",
                new MockMultipartFile("file", "notes.pdf", "application/pdf", "not a pdf".getBytes()),
                Map.of("documentType", "OTHER", "title", "Fake"), id);
        assertThat(fake.expect(422).code()).isEqualTo("UNSUPPORTED_FILE");
        Response exe = hr.upload("/api/v1/employees/{id}/documents",
                new MockMultipartFile("file", "tool.exe", "application/octet-stream", "MZ".getBytes()),
                Map.of("documentType", "OTHER", "title", "Exe"), id);
        assertThat(exe.expect(422).code()).isEqualTo("UNSUPPORTED_FILE");

        hr.delete("/api/v1/employees/{id}/documents/{doc}", id, documentId).expect(204);
        assertThat(hr.get("/api/v1/employees/{id}/documents", id).expect(200).body()).isEmpty();
        hr.get("/api/v1/employees/{id}/documents/{doc}/content", id, documentId).expect(404);
    }

    @Test
    void emergencyContactsKeepASinglePrimary() throws Exception {
        String id = hr.post("/api/v1/employees", employeeRequest(departmentId, clerkId, "Ramos")).expect(201).text("id");
        JsonNode first = hr.post("/api/v1/employees/{id}/emergency-contacts", contact("Ana Ramos", false), id).expect(201).body();
        assertThat(first.get("primary").asBoolean()).as("first contact becomes primary").isTrue();
        JsonNode second = hr.post("/api/v1/employees/{id}/emergency-contacts", contact("Ben Ramos", true), id).expect(201).body();
        assertThat(second.get("primary").asBoolean()).isTrue();

        JsonNode contacts = hr.get("/api/v1/employees/{id}/emergency-contacts", id).expect(200).body();
        assertThat(contacts).hasSize(2);
        assertThat(contacts.get(0).get("name").asString()).isEqualTo("Ben Ramos");
        assertThat(contacts.get(1).get("primary").asBoolean()).isFalse();

        hr.delete("/api/v1/employees/{id}/emergency-contacts/{c}", id, first.get("id").asString()).expect(204);
        assertThat(hr.get("/api/v1/employees/{id}/emergency-contacts", id).expect(200).body()).hasSize(1);
    }

    @Test
    void departmentWithEmployeesCannotBeDeactivatedAndPositionsStayInTheirDepartment() throws Exception {
        hr.post("/api/v1/employees", employeeRequest(departmentId, clerkId, "Santos")).expect(201);
        JsonNode department = hr.get("/api/v1/departments").expect(200).body();
        JsonNode mine = null;
        for (JsonNode d : department) {
            if (d.get("id").asString().equals(departmentId)) {
                mine = d;
            }
        }
        assertThat(mine).isNotNull();
        assertThat(mine.get("activeEmployeeCount").asLong()).isEqualTo(1);

        Map<String, Object> deactivate = new HashMap<>();
        deactivate.put("code", mine.get("code").asString());
        deactivate.put("name", mine.get("name").asString());
        deactivate.put("active", false);
        deactivate.put("version", mine.get("version").asLong());
        assertThat(hr.put("/api/v1/departments/{id}", deactivate, departmentId).expect(422).code())
                .isEqualTo("DEPARTMENT_IN_USE");

        String other = createDepartment(hr);
        Map<String, Object> move = Map.of("departmentId", other, "title", "Clerk", "active", true, "version", 0);
        assertThat(hr.put("/api/v1/positions/{id}", move, clerkId).expect(422).code()).isEqualTo("POSITION_DEPARTMENT_FIXED");
        assertThat(hr.post("/api/v1/positions", Map.of("departmentId", departmentId, "title", "clerk", "active", true))
                .expect(409).code()).isEqualTo("DUPLICATE_POSITION");
    }

    private List<String> searchIds(String query) throws Exception {
        JsonNode page = hr.get("/api/v1/employees?" + query).expect(200).body();
        return page.get("items").valueStream().map(item -> item.get("id").asString()).toList();
    }

    private static Map<String, Object> change(String type, String date, Map<String, Object> fields, long version) {
        Map<String, Object> change = new HashMap<>(fields);
        change.put("changeType", type);
        change.put("effectiveDate", date);
        change.put("version", version);
        return change;
    }

    private static Map<String, Object> contact(String name, boolean primary) {
        return Map.of("name", name, "relationship", "Sibling", "phoneNumber", "09171234567", "primary", primary);
    }
}
