package com.company.hris.attendance;

import static com.company.hris.attendance.AttendanceFixtures.assign;
import static com.company.hris.attendance.AttendanceFixtures.createDayShift;
import static com.company.hris.attendance.AttendanceFixtures.createEmployee;
import static com.company.hris.attendance.AttendanceFixtures.dayShift;
import static com.company.hris.attendance.AttendanceFixtures.employeeNumber;
import static com.company.hris.attendance.AttendanceFixtures.nextMonday;
import static com.company.hris.attendance.AttendanceFixtures.punch;
import static com.company.hris.attendance.AttendanceFixtures.unique;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class AttendanceApiIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;
    @Autowired
    JdbcTemplate jdbc;

    TestApi hr;
    TestApi timekeeper;
    String employeeId;
    String shiftId;

    @BeforeEach
    void setUp() throws Exception {
        hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        timekeeper = TestApi.signIn(mvc, json, testUsers.create("TIMEKEEPING"), TestUsers.PASSWORD);
        employeeId = createEmployee(hr);
        shiftId = createDayShift(hr);
    }

    @Test
    void shiftValidationAndDuplicateCode() throws Exception {
        Map<String, Object> bad = dayShift(unique("BAD"));
        bad.put("breakStart", "07:00");
        assertThat(hr.post("/api/v1/shifts", bad).expect(422).code()).isEqualTo("INVALID_SHIFT");

        Map<String, Object> night = dayShift(unique("NIGHT"));
        night.put("startTime", "22:00");
        night.put("endTime", "06:00");
        night.put("breakStart", "02:00");
        JsonNode created = hr.post("/api/v1/shifts", night).expect(201).body();
        assertThat(created.get("overnight").asBoolean()).isTrue();
        assertThat(created.get("scheduledMinutes").asInt()).isEqualTo(420);

        assertThat(hr.post("/api/v1/shifts", night).expect(409).code()).isEqualTo("DUPLICATE_SHIFT");
    }

    @Test
    void assignedShiftKeepsItsTimesButMayBeRenamed() throws Exception {
        assign(hr, employeeId, shiftId, "2024-01-08");
        JsonNode shift = hr.get("/api/v1/shifts").expect(200).body();
        JsonNode mine = null;
        for (JsonNode s : shift) {
            if (s.get("id").asString().equals(shiftId)) {
                mine = s;
            }
        }
        Map<String, Object> update = dayShift(mine.get("code").asString());
        update.put("version", mine.get("version").asLong());
        update.put("endTime", "18:00");
        assertThat(hr.put("/api/v1/shifts/{id}", update, shiftId).expect(422).code()).isEqualTo("SHIFT_IN_USE");

        update.put("endTime", "17:00");
        update.put("name", "Renamed day shift");
        assertThat(hr.put("/api/v1/shifts/{id}", update, shiftId).expect(200).text("name"))
                .isEqualTo("Renamed day shift");
    }

    @Test
    void newScheduleClosesThePreviousOneAndCannotBeBackDated() throws Exception {
        assign(hr, employeeId, shiftId, "2024-01-08");
        String second = createDayShift(hr);
        assign(hr, employeeId, second, "2025-02-01");

        JsonNode schedules = hr.get("/api/v1/employees/{id}/schedules", employeeId).expect(200).body();
        assertThat(schedules).hasSize(2);
        assertThat(schedules.get(0).get("effectiveTo").isNull()).isTrue();
        assertThat(schedules.get(1).get("effectiveTo").asString()).isEqualTo("2025-01-31");
        assertThat(schedules.get(1).get("restDays").toString()).isEqualTo("[\"SATURDAY\",\"SUNDAY\"]");

        Map<String, Object> backDated = Map.of("shiftId", shiftId, "restDays", List.of("SUNDAY"),
                "effectiveFrom", "2025-01-15", "reason", "Correction");
        assertThat(hr.post("/api/v1/employees/{id}/schedules", backDated, employeeId).expect(422).code())
                .isEqualTo("INVALID_DATE");

        String other = createEmployee(hr);
        Map<String, Object> beforeHire = Map.of("shiftId", shiftId, "restDays", List.of("SUNDAY"),
                "effectiveFrom", "2023-12-01", "reason", "x");
        assertThat(hr.post("/api/v1/employees/{id}/schedules", beforeHire, other).expect(422).code())
                .isEqualTo("INVALID_DATE");

        Map<String, Object> noWorkDays = Map.of("shiftId", shiftId, "effectiveFrom", "2025-03-01", "reason", "x",
                "restDays", List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"));
        hr.post("/api/v1/employees/{id}/schedules", noWorkDays, other).expect(400);

        assertThatThrownBy(() -> jdbc.update("delete from employee_schedules where employee_id = ?::uuid", employeeId))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void holidaysAreUniquePerDate() throws Exception {
        LocalDate date = nextMonday();
        Map<String, Object> holiday = Map.of("date", date.toString(), "name", "Company test holiday", "type",
                "SPECIAL_NON_WORKING");
        String id = hr.post("/api/v1/holidays", holiday).expect(201).text("id");
        assertThat(hr.post("/api/v1/holidays", holiday).expect(409).code()).isEqualTo("DUPLICATE_HOLIDAY");

        JsonNode year = hr.get("/api/v1/holidays?year=" + date.getYear()).expect(200).body();
        assertThat(year.toString()).contains(id);
        hr.delete("/api/v1/holidays/{id}", id).expect(204);
        hr.post("/api/v1/holidays", holiday).expect(201);
    }

    @Test
    void dtrComputesLateOvertimeAbsenceHolidayAndRestDay() throws Exception {
        LocalDate monday = nextMonday();
        assign(hr, employeeId, shiftId, "2024-01-08");
        hr.post("/api/v1/holidays", Map.of("date", monday.plusDays(2).toString(), "name", "Test regular holiday",
                "type", "REGULAR")).expect(201);

        punch(timekeeper, employeeId, monday + "T08:10", "IN");
        punch(timekeeper, employeeId, monday + "T17:30", "OUT");
        punch(timekeeper, employeeId, monday.plusDays(3) + "T08:00", "IN");

        JsonNode dtr = hr.get("/api/v1/employees/{id}/dtr?from=" + monday + "&to=" + monday.plusDays(6), employeeId)
                .expect(200).body();
        JsonNode days = dtr.get("days");
        assertThat(days).hasSize(7);
        assertThat(days.get(0).get("status").asString()).isEqualTo("PRESENT");
        assertThat(days.get(0).get("lateMinutes").asInt()).isEqualTo(10);
        assertThat(days.get(0).get("overtimeMinutes").asInt()).isEqualTo(30);
        assertThat(days.get(0).get("regularMinutes").asInt()).isEqualTo(470);
        assertThat(days.get(1).get("status").asString()).isEqualTo("ABSENT");
        assertThat(days.get(2).get("status").asString()).isEqualTo("HOLIDAY");
        assertThat(days.get(2).get("holidayName").asString()).isEqualTo("Test regular holiday");
        assertThat(days.get(3).get("status").asString()).isEqualTo("INCOMPLETE");
        assertThat(days.get(5).get("status").asString()).isEqualTo("REST_DAY");
        assertThat(days.get(5).get("restDay").asBoolean()).isTrue();
        assertThat(dtr.at("/totals/daysPresent").asInt()).isEqualTo(1);
        assertThat(dtr.at("/totals/daysAbsent").asInt()).isEqualTo(2);
        assertThat(dtr.at("/totals/lateMinutes").asInt()).isEqualTo(10);
        assertThat(dtr.get("employeeName").asString()).startsWith("Cruz");
    }

    @Test
    void dtrBeforeHireAndWithoutScheduleIsLabelled() throws Exception {
        JsonNode days = hr.get("/api/v1/employees/{id}/dtr?from=2024-01-06&to=2024-01-09", employeeId)
                .expect(200).body().get("days");
        assertThat(days.get(0).get("status").asString()).isEqualTo("NOT_EMPLOYED");
        assertThat(days.get(2).get("status").asString()).isEqualTo("NO_SCHEDULE");
    }

    @Test
    void voidedPunchIsKeptButNotCounted() throws Exception {
        LocalDate monday = nextMonday();
        assign(hr, employeeId, shiftId, "2024-01-08");
        punch(timekeeper, employeeId, monday + "T08:00", "IN");
        punch(timekeeper, employeeId, monday + "T17:00", "OUT");

        JsonNode punches = hr.get("/api/v1/employees/{id}/punches?from=" + monday + "&to=" + monday, employeeId)
                .expect(200).body();
        assertThat(punches).hasSize(2);
        String outId = punches.get(1).get("id").asString();
        assertThat(punches.get(1).get("source").asString()).isEqualTo("MANUAL");
        assertThat(punches.get(1).get("reason").asString()).isEqualTo("Forgot to scan");

        timekeeper.post("/api/v1/employees/{id}/punches/{pid}/void", Map.of("reason", "Wrong employee"), employeeId, outId)
                .expect(200);
        assertThat(timekeeper.post("/api/v1/employees/{id}/punches/{pid}/void", Map.of("reason", "again"), employeeId, outId)
                .expect(409).code()).isEqualTo("ALREADY_VOIDED");

        punches = hr.get("/api/v1/employees/{id}/punches?from=" + monday + "&to=" + monday, employeeId).body();
        assertThat(punches).hasSize(2);
        assertThat(punches.get(1).get("voided").asBoolean()).isTrue();
        assertThat(punches.get(1).get("voidReason").asString()).isEqualTo("Wrong employee");

        JsonNode day = hr.get("/api/v1/employees/{id}/dtr?from=" + monday + "&to=" + monday, employeeId)
                .body().get("days").get(0);
        assertThat(day.get("status").asString()).isEqualTo("INCOMPLETE");
        assertThat(day.get("punchCount").asInt()).isEqualTo(1);

        assertThatThrownBy(() -> jdbc.update("update attendance_punches set punch_type = 'OUT' where employee_id = ?::uuid", employeeId))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("delete from attendance_punches where employee_id = ?::uuid", employeeId))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("delete from attendance_punch_voids where punch_id = ?::uuid", outId))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void manualPunchRules() throws Exception {
        String future = LocalDate.now(java.time.ZoneId.of("Asia/Manila")).plusDays(2) + "T08:00";
        assertThat(timekeeper.post("/api/v1/employees/{id}/punches", Map.of("punchTime", future, "type", "IN",
                "reason", "x"), employeeId).expect(422).code()).isEqualTo("FUTURE_PUNCH");
        timekeeper.post("/api/v1/employees/{id}/punches", Map.of("punchTime", "2025-01-06T08:00", "type", "IN",
                "reason", " "), employeeId).expect(400);
        punch(timekeeper, employeeId, "2025-01-06T08:00", "IN");
        assertThat(timekeeper.post("/api/v1/employees/{id}/punches", Map.of("punchTime", "2025-01-06T08:00", "type", "IN",
                "reason", "again"), employeeId).expect(409).code()).isEqualTo("DUPLICATE_PUNCH");

        assertThat(hr.get("/api/v1/employees/{id}/dtr?from=2025-01-01&to=2025-03-31", employeeId).expect(422).code())
                .isEqualTo("INVALID_RANGE");
        long audits = jdbc.queryForObject("select count(*) from audit_logs where action = 'PUNCH_ADDED_MANUALLY' "
                + "and entity_id = ?", Long.class, employeeId);
        assertThat(audits).isEqualTo(1);
    }

    @Test
    void csvImportIsAllOrNothingAndSkipsDuplicates() throws Exception {
        LocalDate monday = nextMonday();
        String number = employeeNumber(hr, employeeId);
        String csv = "\uFEFFemployee_number,date,time,type\r\n"
                + number + "," + monday + ",07:58,IN\r\n"
                + number.toLowerCase() + "," + monday + ",5:04 PM,out\r\n"
                + "\"" + number + "\"," + monday.getMonthValue() + "/" + monday.getDayOfMonth() + "/" + monday.getYear()
                + ",17:04,OUT\r\n"
                + "\r\n";

        JsonNode first = importCsv(csv).expect(200).body();
        assertThat(first.get("committed").asBoolean()).isTrue();
        assertThat(first.get("totalRows").asInt()).isEqualTo(3);
        assertThat(first.get("inserted").asInt()).isEqualTo(2);
        assertThat(first.get("duplicates").asInt()).isEqualTo(1);

        JsonNode again = importCsv(csv).expect(200).body();
        assertThat(again.get("inserted").asInt()).isZero();
        assertThat(again.get("duplicates").asInt()).isEqualTo(3);

        String bad = "employee_number,date,time\n"
                + number + "," + monday.plusDays(1) + ",08:00\n"
                + "NOPE-404," + monday.plusDays(1) + ",08:00\n"
                + number + ",2025-02-30,08:00\n"
                + number + "," + monday.plusDays(1) + ",25:00\n";
        JsonNode rejected = importCsv(bad).expect(200).body();
        assertThat(rejected.get("committed").asBoolean()).isFalse();
        assertThat(rejected.get("errors")).hasSize(3);
        assertThat(rejected.get("errors").get(0).get("line").asInt()).isEqualTo(3);
        assertThat(rejected.get("errors").get(0).get("message").asString()).contains("NOPE-404");

        JsonNode punches = hr.get("/api/v1/employees/{id}/punches?from=" + monday + "&to=" + monday.plusDays(1),
                employeeId).body();
        assertThat(punches).hasSize(2);
        assertThat(punches.get(0).get("source").asString()).isEqualTo("CSV_IMPORT");

        JsonNode missingColumn = importCsv("number,date,time\nX,2025-01-01,08:00\n").expect(200).body();
        assertThat(missingColumn.get("errors").get(0).get("message").asString()).contains("employee_number");

        long batches = jdbc.queryForObject("select count(*) from attendance_import_batches where imported_by is not null",
                Long.class);
        assertThat(batches).isGreaterThanOrEqualTo(2);
    }

    @Test
    void excelFilesImportLikeCsv() throws Exception {
        LocalDate monday = nextMonday().plusWeeks(1);
        String number = employeeNumber(hr, employeeId);
        byte[] xlsx;
        try (XSSFWorkbook book = new XSSFWorkbook()) {
            CellStyle dateStyle = book.createCellStyle();
            dateStyle.setDataFormat(book.createDataFormat().getFormat("yyyy-mm-dd"));
            CellStyle timeStyle = book.createCellStyle();
            timeStyle.setDataFormat(book.createDataFormat().getFormat("hh:mm"));
            Sheet sheet = book.createSheet();
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("employee_number");
            header.createCell(1).setCellValue("date");
            header.createCell(2).setCellValue("time");
            header.createCell(3).setCellValue("type");
            double[] times = {(8 * 60) / 1440.0, (17 * 60 + 1) / 1440.0};
            for (int i = 0; i < times.length; i++) {
                Row row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue(number);
                row.createCell(1).setCellValue(monday);
                row.getCell(1).setCellStyle(dateStyle);
                row.createCell(2).setCellValue(times[i]);
                row.getCell(2).setCellStyle(timeStyle);
                row.createCell(3).setCellValue(i == 0 ? "IN" : "OUT");
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            book.write(out);
            xlsx = out.toByteArray();
        }

        JsonNode result = timekeeper.upload("/api/v1/attendance/punch-imports",
                new MockMultipartFile("file", "punches.xlsx", "application/octet-stream", xlsx), Map.of())
                .expect(200).body();
        assertThat(result.get("committed").asBoolean()).isTrue();
        assertThat(result.get("fileName").asString()).isEqualTo("punches.xlsx");
        assertThat(result.get("inserted").asInt()).isEqualTo(2);

        JsonNode punches = hr.get("/api/v1/employees/{id}/punches?from=" + monday + "&to=" + monday, employeeId).body();
        assertThat(punches).hasSize(2);
        assertThat(Instant.parse(punches.get(1).get("punchTime").asString()))
                .isEqualTo(monday.atTime(17, 1).atZone(ZoneId.of("Asia/Manila")).toInstant());

        byte[] broken = {'P', 'K', 3, 4, 9, 9, 9, 9};
        assertThat(timekeeper.upload("/api/v1/attendance/punch-imports",
                new MockMultipartFile("file", "broken.xlsx", "application/octet-stream", broken), Map.of())
                .expect(422).code()).isEqualTo("INVALID_FILE");
    }

    private TestApi.Response importCsv(String csv) throws Exception {
        return timekeeper.upload("/api/v1/attendance/punch-imports",
                new MockMultipartFile("file", "punches.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)), Map.of());
    }
}
