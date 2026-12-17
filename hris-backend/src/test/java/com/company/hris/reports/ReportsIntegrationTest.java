package com.company.hris.reports;

import static com.company.hris.attendance.AttendanceFixtures.assign;
import static com.company.hris.attendance.AttendanceFixtures.createDayShift;
import static com.company.hris.attendance.AttendanceFixtures.createEmployee;
import static com.company.hris.attendance.AttendanceFixtures.employeeNumber;
import static com.company.hris.attendance.AttendanceFixtures.punch;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** People, attendance and audit reports, and the dashboard. Payroll reports are checked in the payroll test. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReportsIntegrationTest extends IntegrationTest {

    /** A week no other test uses: Monday late, Tuesday overtime, Wednesday absent. */
    static final LocalDate MONDAY = LocalDate.of(2024, 11, 4);

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;

    TestApi hr;
    TestApi timekeeper;
    TestApi employeeUser;
    String employeeId;
    String number;

    @BeforeAll
    void setUp() throws Exception {
        hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        timekeeper = TestApi.signIn(mvc, json, testUsers.create("TIMEKEEPING"), TestUsers.PASSWORD);
        employeeUser = TestApi.signIn(mvc, json, testUsers.create("EMPLOYEE"), TestUsers.PASSWORD);
        employeeId = createEmployee(hr);
        number = employeeNumber(hr, employeeId);
        assign(hr, employeeId, createDayShift(hr), "2024-01-08");
        punch(timekeeper, employeeId, MONDAY + "T08:20", "IN");
        punch(timekeeper, employeeId, MONDAY + "T17:00", "OUT");
        punch(timekeeper, employeeId, MONDAY.plusDays(1) + "T07:55", "IN");
        punch(timekeeper, employeeId, MONDAY.plusDays(1) + "T19:00", "OUT");
        punch(timekeeper, employeeId, MONDAY.plusDays(3) + "T07:58", "IN");
        punch(timekeeper, employeeId, MONDAY.plusDays(3) + "T17:02", "OUT");
        punch(timekeeper, employeeId, MONDAY.plusDays(4) + "T07:58", "IN");
        punch(timekeeper, employeeId, MONDAY.plusDays(4) + "T17:02", "OUT");
    }

    static JsonNode row(JsonNode report, int column, String value) {
        for (JsonNode row : report.get("rows")) {
            if (row.get(column).asString().equals(value)) {
                return row;
            }
        }
        throw new AssertionError(value + " not in " + report.get("rows"));
    }

    static List<String> headers(JsonNode report) {
        List<String> headers = new ArrayList<>();
        report.get("columns").forEach(c -> headers.add(c.get("header").asString()));
        return headers;
    }

    String range() {
        return "from=" + MONDAY + "&to=" + MONDAY.plusDays(6);
    }

    @Test
    void masterlistShowsRatesOnlyToThoseAllowedToSeeThem() throws Exception {
        JsonNode list = hr.get("/api/v1/reports/employees?status=CURRENT").expect(200).body();
        assertThat(headers(list)).contains("Employee no.", "Department", "Rate");
        assertThat(row(list, 0, number).get(5).asString()).isEqualTo("Active");
        assertThat(list.toString()).doesNotContainIgnoringCase("tin").contains("Government ID numbers are not included");
        assertThat(hr.get("/api/v1/reports/employees?status=BOGUS").expect(422).code()).isEqualTo("INVALID_FILTER");
        employeeUser.get("/api/v1/reports/employees").expect(403);

        TestApi.Response pdf = hr.get("/api/v1/reports/employees?format=pdf").expect(200);
        var reader = new com.lowagie.text.pdf.PdfReader(pdf.bytes());
        var extractor = new com.lowagie.text.pdf.parser.PdfTextExtractor(reader);
        StringBuilder text = new StringBuilder();
        for (int page = 1; page <= reader.getNumberOfPages(); page++) {
            text.append(extractor.getTextFromPage(page));
        }
        assertThat(extractor.getTextFromPage(1)).contains("Employee Masterlist");
        assertThat(text.toString()).contains(number, "Government ID numbers are not included");
    }

    @Test
    void attendanceReportsComeFromTheTimeRecord() throws Exception {
        JsonNode dtr = hr.get("/api/v1/reports/dtr?employeeId=" + employeeId + "&" + range()).expect(200).body();
        assertThat(dtr.get("rows")).hasSize(7);
        JsonNode monday = dtr.get("rows").get(0);
        assertThat(monday.get(2).asString()).isEqualTo("Present");
        assertThat(monday.get(4).asString()).isEqualTo("8:20 AM");
        assertThat(monday.get(7).asString()).isNotEqualTo("0:00");
        assertThat(dtr.get("rows").get(2).get(2).asString()).isEqualTo("Absent");
        assertThat(dtr.get("rows").get(1).get(9).asString()).isEqualTo("2:00");
        assertThat(dtr.get("notes").toString()).contains("signature");

        JsonNode late = hr.get("/api/v1/reports/late-undertime?" + range()).expect(200).body();
        assertThat(row(late, 1, number).get(0).asString()).isEqualTo("Nov 4, 2024");
        JsonNode overtime = hr.get("/api/v1/reports/overtime?" + range()).expect(200).body();
        JsonNode ot = row(overtime, 1, number);
        assertThat(ot.get(5).asString()).isEqualTo("2:00");
        assertThat(ot.get(7).asString()).isEqualTo("2:00");

        JsonNode summary = hr.get("/api/v1/reports/attendance-summary?" + range()).expect(200).body();
        JsonNode mine = row(summary, 0, number);
        assertThat(mine.get(2).asString()).isEqualTo("4");
        assertThat(mine.get(3).asString()).isEqualTo("1");
        assertThat(mine.get(6).asString()).isEqualTo("1");

        assertThat(hr.get("/api/v1/reports/attendance-summary?from=2024-01-01&to=2024-12-31").expect(422).code())
                .isEqualTo("RANGE_TOO_LONG");
        assertThat(hr.get("/api/v1/reports/overtime?from=2024-02-01&to=2024-01-01").expect(422).code())
                .isEqualTo("INVALID_RANGE");
        hr.get("/api/v1/reports/overtime?from=yesterday&to=2024-01-01").expect(400);
        employeeUser.get("/api/v1/reports/dtr?employeeId=" + employeeId + "&" + range()).expect(403);

        TestApi.Response xlsx = hr.get("/api/v1/reports/dtr?employeeId=" + employeeId + "&" + range()
                + "&format=xlsx").expect(200);
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(xlsx.bytes()))) {
            var sheet = book.getSheetAt(0);
            for (var r : sheet) {
                if (r.getCell(9) != null && r.getCell(0) != null
                        && r.getCell(0).getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                        && r.getCell(0).getLocalDateTimeCellValue().toLocalDate().equals(MONDAY.plusDays(1))) {
                    // 120 minutes stored as a fraction of a day, shown as [h]:mm
                    assertThat(r.getCell(9).getNumericCellValue() * 1440).isCloseTo(120, org.assertj.core.data.Offset.offset(0.001));
                    assertThat(r.getCell(9).getCellStyle().getDataFormatString()).isEqualTo("[h]:mm");
                    return;
                }
            }
        }
        throw new AssertionError("Tuesday not found in the workbook");
    }

    @Test
    void leaveAndAuditReportsNeedTheirPermissions() throws Exception {
        hr.get("/api/v1/reports/leave?" + range()).expect(200);
        assertThat(hr.get("/api/v1/reports/leave?" + range() + "&status=MAYBE").expect(422).code())
                .isEqualTo("INVALID_FILTER");
        employeeUser.get("/api/v1/reports/leave?" + range()).expect(403);

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Manila"));
        String auditRange = "from=" + today.minusDays(1) + "&to=" + today.plusDays(1);
        hr.get("/api/v1/reports/audit?" + auditRange).expect(403);
        TestApi admin = TestApi.signIn(mvc, json, testUsers.create("ADMIN"), TestUsers.PASSWORD);
        // input that looks like SQL is only ever a bound value
        JsonNode injected = admin.get("/api/v1/reports/audit?" + auditRange + "&action=' OR 1=1 --").expect(200).body();
        assertThat(injected.get("rows")).isEmpty();
        JsonNode audit = admin.get("/api/v1/reports/audit?" + auditRange + "&action=LOGIN").expect(200).body();
        assertThat(audit.get("rows").size()).isGreaterThan(0);
        admin.get("/api/v1/reports/audit?" + auditRange + "&format=xlsx").expect(200);
        JsonNode exported = admin.get("/api/v1/reports/audit?" + auditRange + "&action=REPORT_EXPORTED").expect(200).body();
        assertThat(exported.get("rows").toString()).contains("audit");
    }

    @Test
    void timeChangesShowWhoChangedTimeAndWhy() throws Exception {
        timekeeper.put("/api/v1/employees/{id}/overtime-approvals", Map.of("workDate", MONDAY.plusDays(1).toString(),
                "approvedMinutes", 60, "reason", "Year-end inventory"), employeeId).expect(200);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Manila"));
        String changedRange = "from=" + today.minusDays(1) + "&to=" + today.plusDays(1);

        JsonNode report = hr.get("/api/v1/reports/time-changes?" + changedRange).expect(200).body();
        assertThat(headers(report)).containsExactly("Changed at", "By", "Employee no.", "Employee", "Change",
                "Affects", "Reason");
        List<JsonNode> mine = new ArrayList<>();
        report.get("rows").forEach(r -> {
            if (r.get(2).asString().equals(number)) {
                mine.add(r);
            }
        });
        assertThat(mine).hasSize(9);
        JsonNode added = mine.getFirst();
        assertThat(added.get(4).asString()).isEqualTo("Punch added");
        assertThat(added.get(5).asString()).isEqualTo("Nov 4, 2024 8:20 AM, IN");
        assertThat(added.get(6).asString()).isEqualTo("Forgot to scan");
        assertThat(added.get(1).asString()).startsWith("user");
        JsonNode approved = mine.getLast();
        assertThat(approved.get(4).asString()).isEqualTo("Overtime approved");
        assertThat(approved.get(5).asString()).isEqualTo("Nov 5, 2024, 1:00");
        assertThat(approved.get(6).asString()).isEqualTo("Year-end inventory");

        assertThat(hr.get("/api/v1/reports/time-changes?" + changedRange + "&format=pdf").expect(200).bytes())
                .startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));
        hr.get("/api/v1/reports/time-changes?" + changedRange + "&format=xlsx").expect(200);
        employeeUser.get("/api/v1/reports/time-changes?" + changedRange).expect(403);
        assertThat(hr.get("/api/v1/reports/time-changes?from=2024-01-01&to=2024-04-03").expect(422).code())
                .isEqualTo("RANGE_TOO_LONG");
    }

    @Test
    void dashboardShowsOnlyWhatTheUserMayRead() throws Exception {
        TestApi admin = TestApi.signIn(mvc, json, testUsers.create("ADMIN"), TestUsers.PASSWORD);
        JsonNode full = admin.get("/api/v1/dashboard").expect(200).body();
        assertThat(full.get("headcount").get("active").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(full.get("attendanceTrend")).hasSize(14);
        assertThat(full.get("payroll").get("lastSixMonths")).hasSize(6);
        assertThat(full.get("recentActivity").size()).isGreaterThan(0);
        assertThat(full.get("pending").get("leaveRequests").isNumber()).isTrue();

        JsonNode limited = employeeUser.get("/api/v1/dashboard").expect(200).body();
        for (String section : List.of("headcount", "attendance", "attendanceTrend", "payroll", "pending",
                "recentActivity")) {
            assertThat(limited.get(section) == null || limited.get(section).isNull()).as(section).isTrue();
        }
        JsonNode hrView = hr.get("/api/v1/dashboard").expect(200).body();
        assertThat(hrView.get("recentActivity") == null || hrView.get("recentActivity").isNull()).isTrue();
        assertThat(hrView.get("attendance").get("scheduled").isNumber()).isTrue();
    }
}
