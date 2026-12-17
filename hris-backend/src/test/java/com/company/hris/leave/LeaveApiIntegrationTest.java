package com.company.hris.leave;

import static com.company.hris.attendance.AttendanceFixtures.assign;
import static com.company.hris.attendance.AttendanceFixtures.createDayShift;
import static com.company.hris.attendance.AttendanceFixtures.createEmployee;
import static com.company.hris.attendance.AttendanceFixtures.unique;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class LeaveApiIntegrationTest extends IntegrationTest {

    /** Each test gets its own week in 2025, so holiday dates never collide. Hire date is 2024-01-08. */
    private static final AtomicInteger WEEK = new AtomicInteger();

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;
    @Autowired
    JdbcTemplate jdbc;

    TestApi hr;
    String employeeId;
    LocalDate monday;

    @BeforeEach
    void setUp() throws Exception {
        hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        employeeId = createEmployee(hr);
        assign(hr, employeeId, createDayShift(hr), "2024-01-08");
        monday = LocalDate.of(2025, 3, 3).plusWeeks(WEEK.getAndIncrement());
    }

    static Map<String, Object> leaveType(String code, boolean paid, boolean tracksBalance, String basis,
                                         boolean halfDay) {
        Map<String, Object> type = new HashMap<>();
        type.put("code", code);
        type.put("name", "Leave " + code);
        type.put("paid", paid);
        type.put("tracksBalance", tracksBalance);
        type.put("countBasis", basis);
        type.put("allowHalfDay", halfDay);
        type.put("active", true);
        return type;
    }

    String createType(boolean paid, boolean tracksBalance, String basis, boolean halfDay) throws Exception {
        return hr.post("/api/v1/leave-types", leaveType(unique("L"), paid, tracksBalance, basis, halfDay))
                .expect(201).text("id");
    }

    static Map<String, Object> leave(String typeId, LocalDate start, LocalDate end, boolean halfDay) {
        return Map.of("leaveTypeId", typeId, "startDate", start.toString(), "endDate", end.toString(),
                "halfDay", halfDay, "reason", "Family matter");
    }

    static Map<String, Object> action(String note, long version) {
        Map<String, Object> body = new HashMap<>();
        body.put("note", note);
        body.put("version", version);
        return body;
    }

    JsonNode balance(String typeId, int year) throws Exception {
        for (JsonNode b : hr.get("/api/v1/employees/{id}/leave-balances?year=" + year, employeeId).expect(200).body()) {
            if (b.get("leaveTypeId").asString().equals(typeId)) {
                return b;
            }
        }
        throw new AssertionError("no balance for " + typeId);
    }

    @Test
    void leaveTypeRulesLockOnceUsed() throws Exception {
        Map<String, Object> type = leaveType(unique("VL"), true, true, "WORK_DAYS", true);
        JsonNode created = hr.post("/api/v1/leave-types", type).expect(201).body();
        String id = created.get("id").asString();
        assertThat(hr.post("/api/v1/leave-types", type).expect(409).code()).isEqualTo("DUPLICATE_LEAVE_TYPE");

        type.put("paid", false);
        type.put("version", created.get("version").asLong());
        JsonNode updated = hr.put("/api/v1/leave-types/{id}", type, id).expect(200).body();
        assertThat(updated.get("paid").asBoolean()).isFalse();

        hr.post("/api/v1/employees/{id}/leave-credits", Map.of("leaveTypeId", id, "year", 2025, "days", 5,
                "reason", "Opening balance"), employeeId).expect(201);

        type.put("paid", true);
        type.put("version", updated.get("version").asLong());
        assertThat(hr.put("/api/v1/leave-types/{id}", type, id).expect(422).code()).isEqualTo("LEAVE_TYPE_IN_USE");
        type.put("paid", false);
        type.put("name", "Renamed leave");
        JsonNode renamed = hr.put("/api/v1/leave-types/{id}", type, id).expect(200).body();
        assertThat(renamed.get("name").asString()).isEqualTo("Renamed leave");
        assertThat(renamed.get("inUse").asBoolean()).isTrue();
    }

    @Test
    void balanceIsReservedByPendingDeductedOnApprovalAndRestoredOnCancel() throws Exception {
        String vl = createType(true, true, "WORK_DAYS", true);
        Map<String, Object> twoDays = leave(vl, monday, monday.plusDays(1), false);
        assertThat(hr.post("/api/v1/employees/{id}/leave-requests", twoDays, employeeId).expect(422).code())
                .isEqualTo("INSUFFICIENT_BALANCE");

        hr.post("/api/v1/employees/{id}/leave-credits", Map.of("leaveTypeId", vl, "year", 2025, "days", 3,
                "reason", "Opening balance"), employeeId).expect(201);
        JsonNode preview = hr.post("/api/v1/employees/{id}/leave-requests/preview", twoDays, employeeId)
                .expect(200).body();
        assertThat(preview.get("days").decimalValue()).isEqualByComparingTo("2");
        assertThat(preview.get("available").decimalValue()).isEqualByComparingTo("3");

        JsonNode filed = hr.post("/api/v1/employees/{id}/leave-requests", twoDays, employeeId).expect(201).body();
        assertThat(filed.get("status").asString()).isEqualTo("PENDING");
        assertThat(filed.get("dates")).hasSize(2);
        String leaveId = filed.get("id").asString();
        JsonNode reserved = balance(vl, 2025);
        assertThat(reserved.get("pending").decimalValue()).isEqualByComparingTo("2");
        assertThat(reserved.get("available").decimalValue()).isEqualByComparingTo("1");

        // the pending days are reserved, so 2 more do not fit
        assertThat(hr.post("/api/v1/employees/{id}/leave-requests",
                leave(vl, monday.plusDays(3), monday.plusDays(4), false), employeeId).expect(422).code())
                .isEqualTo("INSUFFICIENT_BALANCE");
        // and credits under the reserve cannot be removed
        assertThat(hr.post("/api/v1/employees/{id}/leave-credits", Map.of("leaveTypeId", vl, "year", 2025,
                "days", -2, "reason", "Correction"), employeeId).expect(422).code()).isEqualTo("NEGATIVE_BALANCE");

        long version = filed.get("version").asLong();
        assertThat(hr.post("/api/v1/leave-requests/{id}/approve", action(null, version + 1), leaveId).expect(409)
                .code()).isEqualTo("CONCURRENT_UPDATE");
        JsonNode approved = hr.post("/api/v1/leave-requests/{id}/approve", action("Enjoy", version), leaveId)
                .expect(200).body();
        assertThat(approved.get("status").asString()).isEqualTo("APPROVED");
        assertThat(approved.get("decidedBy").isNull()).isFalse();
        JsonNode used = balance(vl, 2025);
        assertThat(used.get("used").decimalValue()).isEqualByComparingTo("2");
        assertThat(used.get("pending").decimalValue()).isEqualByComparingTo("0");
        assertThat(used.get("available").decimalValue()).isEqualByComparingTo("1");
        assertThat(hr.post("/api/v1/leave-requests/{id}/approve", action(null, approved.get("version").asLong()),
                leaveId).expect(409).code()).isEqualTo("LEAVE_NOT_PENDING");

        long approvedVersion = approved.get("version").asLong();
        assertThat(hr.post("/api/v1/leave-requests/{id}/cancel", action(" ", approvedVersion), leaveId).expect(422)
                .code()).isEqualTo("NOTE_REQUIRED");
        JsonNode cancelled = hr.post("/api/v1/leave-requests/{id}/cancel", action("Trip moved", approvedVersion),
                leaveId).expect(200).body();
        assertThat(cancelled.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("cancelReason").asString()).isEqualTo("Trip moved");
        assertThat(balance(vl, 2025).get("available").decimalValue()).isEqualByComparingTo("3");

        JsonNode ledger = hr.get("/api/v1/employees/{id}/leave-ledger?year=2025", employeeId).expect(200).body();
        assertThat(ledger.toString()).contains("\"ADJUSTMENT\"", "\"USED\"", "\"RESTORED\"");
    }

    @Test
    void workDaysSkipHolidaysAndTheTimeRecordShowsTheLeave() throws Exception {
        LocalDate wednesday = monday.plusDays(2);
        hr.post("/api/v1/holidays", Map.of("date", wednesday.toString(), "name", "Leave test holiday",
                "type", "REGULAR")).expect(201);
        String lwop = createType(false, false, "WORK_DAYS", false);

        // Monday to Sunday: 5 weekdays less the holiday
        JsonNode filed = hr.post("/api/v1/employees/{id}/leave-requests", leave(lwop, monday, monday.plusDays(6),
                false), employeeId).expect(201).body();
        assertThat(filed.get("days").decimalValue()).isEqualByComparingTo("4");
        assertThat(filed.get("dates").toString()).doesNotContain(wednesday.toString());

        assertThat(hr.post("/api/v1/employees/{id}/leave-requests", leave(lwop, monday.plusDays(1),
                monday.plusDays(1), false), employeeId).expect(409).code()).isEqualTo("OVERLAPPING_LEAVE");

        String leaveId = filed.get("id").asString();
        hr.post("/api/v1/leave-requests/{id}/approve", action(null, filed.get("version").asLong()), leaveId)
                .expect(200);

        JsonNode dtr = hr.get("/api/v1/employees/{id}/dtr?from=" + monday + "&to=" + monday.plusDays(4), employeeId)
                .expect(200).body();
        JsonNode days = dtr.get("days");
        assertThat(days.get(0).get("status").asString()).isEqualTo("ON_LEAVE");
        assertThat(days.get(0).get("leavePaid").asBoolean()).isFalse();
        assertThat(days.get(2).get("status").asString()).isEqualTo("HOLIDAY");
        assertThat(days.get(2).get("leaveCode").isNull()).isTrue();
        assertThat(dtr.get("totals").get("unpaidLeaveDays").decimalValue()).isEqualByComparingTo("4");
        assertThat(dtr.get("totals").get("daysAbsent").asInt()).isZero();

        JsonNode pending = hr.get("/api/v1/leave-requests?status=APPROVED&employeeId=" + employeeId + "&year=2025")
                .expect(200).body();
        assertThat(pending).hasSize(1);
        assertThat(pending.get(0).get("employeeNumber").isNull()).isFalse();
    }

    @Test
    void rejectionNeedsANoteAndFreesTheDates() throws Exception {
        String lwop = createType(false, false, "WORK_DAYS", false);
        JsonNode filed = hr.post("/api/v1/employees/{id}/leave-requests", leave(lwop, monday, monday, false),
                employeeId).expect(201).body();
        String id = filed.get("id").asString();
        long version = filed.get("version").asLong();
        assertThat(hr.post("/api/v1/leave-requests/{id}/reject", action(null, version), id).expect(422).code())
                .isEqualTo("NOTE_REQUIRED");
        JsonNode rejected = hr.post("/api/v1/leave-requests/{id}/reject", action("Peak season", version), id)
                .expect(200).body();
        assertThat(rejected.get("status").asString()).isEqualTo("REJECTED");
        assertThat(hr.post("/api/v1/leave-requests/{id}/cancel", action("x", rejected.get("version").asLong()), id)
                .expect(409).code()).isEqualTo("LEAVE_CLOSED");
        hr.post("/api/v1/employees/{id}/leave-requests", leave(lwop, monday, monday, false), employeeId).expect(201);
    }

    @Test
    void halfDayYearBoundaryAndScheduleRules() throws Exception {
        String noHalf = createType(false, false, "WORK_DAYS", false);
        assertThat(hr.post("/api/v1/employees/{id}/leave-requests", leave(noHalf, monday, monday, true), employeeId)
                .expect(422).code()).isEqualTo("INVALID_HALF_DAY");

        String sl = createType(true, true, "WORK_DAYS", true);
        hr.post("/api/v1/employees/{id}/leave-credits", Map.of("leaveTypeId", sl, "year", 2025, "days", 1,
                "reason", "Opening balance"), employeeId).expect(201);
        JsonNode half = hr.post("/api/v1/employees/{id}/leave-requests", leave(sl, monday, monday, true), employeeId)
                .expect(201).body();
        assertThat(half.get("days").decimalValue()).isEqualByComparingTo("0.5");

        assertThat(hr.post("/api/v1/employees/{id}/leave-requests", leave(sl, LocalDate.of(2025, 12, 31),
                LocalDate.of(2026, 1, 2), false), employeeId).expect(422).code()).isEqualTo("CROSSES_YEAR");

        String maternity = createType(true, false, "CALENDAR_DAYS", false);
        JsonNode calendar = hr.post("/api/v1/employees/{id}/leave-requests/preview",
                leave(maternity, monday.plusDays(1), monday.plusDays(7), false), employeeId).expect(200).body();
        assertThat(calendar.get("days").decimalValue()).isEqualByComparingTo("7");
        assertThat(calendar.get("available").isNull()).isTrue();

        String unscheduled = createEmployee(hr);
        assertThat(hr.post("/api/v1/employees/{id}/leave-requests", leave(noHalf, monday, monday, false), unscheduled)
                .expect(422).code()).isEqualTo("NO_SCHEDULE");
        assertThat(hr.post("/api/v1/employees/{id}/leave-requests", leave(noHalf, LocalDate.of(2023, 6, 1),
                LocalDate.of(2023, 6, 1), false), employeeId).expect(422).code()).isEqualTo("NOT_EMPLOYED");
    }

    @Test
    void yearlyCreditIsGivenOncePerEmployee() throws Exception {
        String vl = createType(true, true, "WORK_DAYS", false);
        Map<String, Object> request = Map.of("leaveTypeId", vl, "year", 2026, "days", 5, "reason", "2026 credits");
        JsonNode first = hr.post("/api/v1/leave-credits/yearly", request).expect(200).body();
        assertThat(first.get("credited").asInt()).isGreaterThanOrEqualTo(1);
        JsonNode second = hr.post("/api/v1/leave-credits/yearly", request).expect(200).body();
        assertThat(second.get("credited").asInt()).isZero();
        assertThat(second.get("skipped").asInt()).isEqualTo(first.get("credited").asInt());
        assertThat(balance(vl, 2026).get("credited").decimalValue()).isEqualByComparingTo("5");

        String unpaid = createType(false, false, "WORK_DAYS", false);
        assertThat(hr.post("/api/v1/leave-credits/yearly", Map.of("leaveTypeId", unpaid, "year", 2026, "days", 5,
                "reason", "x")).expect(422).code()).isEqualTo("NO_BALANCE");
    }

    @Test
    void databaseKeepsFiledLeaveAndLedgerUnchanged() throws Exception {
        String vl = createType(true, true, "WORK_DAYS", false);
        hr.post("/api/v1/employees/{id}/leave-credits", Map.of("leaveTypeId", vl, "year", 2025, "days", 2,
                "reason", "Opening balance"), employeeId).expect(201);
        JsonNode filed = hr.post("/api/v1/employees/{id}/leave-requests", leave(vl, monday, monday, false),
                employeeId).expect(201).body();
        String id = filed.get("id").asString();
        hr.post("/api/v1/leave-requests/{id}/approve", action(null, filed.get("version").asLong()), id).expect(200);

        assertThatThrownBy(() -> jdbc.update("update leave_requests set end_date = end_date + 1 where id = ?::uuid", id))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("update leave_requests set status = 'PENDING' where id = ?::uuid", id))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("delete from leave_requests where id = ?::uuid", id))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("delete from leave_ledger_entries where employee_id = ?::uuid",
                employeeId)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("delete from leave_request_days where leave_request_id = ?::uuid", id))
                .isInstanceOf(DataAccessException.class);
    }
}
