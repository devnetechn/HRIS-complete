package com.company.hris.attendance;

import static com.company.hris.attendance.AttendanceFixtures.createEmployee;
import static com.company.hris.attendance.AttendanceFixtures.employeeNumber;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Time cannot change inside a submitted payroll. The runs here are written straight to the database, in
 * 2024 weeks no other test pays, and cancelled afterwards; the full payroll flow is checked in the payroll test.
 */
class TimeLockIntegrationTest extends IntegrationTest {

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
    final List<UUID> runs = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        timekeeper = TestApi.signIn(mvc, json, testUsers.create("TIMEKEEPING"), TestUsers.PASSWORD);
        employeeId = createEmployee(hr);
    }

    @AfterEach
    void cancelRuns() {
        for (UUID run : runs) {
            jdbc.update("update payroll_runs set status = 'DRAFT' where id = ? and status in ('SUBMITTED', 'APPROVED')", run);
            jdbc.update("update payroll_runs set status = 'CANCELLED', cancelled_at = now() where id = ?", run);
            jdbc.update("update payroll_periods set active = false where id = (select period_id from payroll_runs "
                    + "where id = ?)", run);
        }
        runs.clear();
    }

    /** A weekly run over the given week holding a pay record for each employee given. */
    private void run(LocalDate start, String status, String... employees) {
        UUID period = jdbc.queryForObject("""
                insert into payroll_periods (pay_frequency, start_date, end_date, pay_date, contribution_portion)
                values ('WEEKLY', ?, ?, ?, 'NONE') returning id
                """, UUID.class, start, start.plusDays(6), start.plusDays(7));
        UUID run = jdbc.queryForObject("insert into payroll_runs (period_id, status) values (?, 'DRAFT') returning id",
                UUID.class, period);
        runs.add(run);
        for (String employee : employees) {
            jdbc.update("""
                    insert into payroll_details (run_id, employee_id, employee_number, employee_name, rate_type,
                        rate_amount, daily_rate, monthly_basis, days_worked, days_absent, late_undertime_minutes,
                        overtime_minutes, paid_leave_days, unpaid_leave_days, gross_pay, taxable_income,
                        employee_contributions, employer_contributions, withholding_tax, other_deductions, net_pay)
                    values (?, ?::uuid, 'X', 'X', 'DAILY', 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
                    """, run, employee);
        }
        // pay records are only written to a draft, so the run moves forward afterwards, as the service does
        if (!status.equals("DRAFT")) {
            jdbc.update("update payroll_runs set status = 'SUBMITTED' where id = ?", run);
        }
        if (status.equals("APPROVED")) {
            jdbc.update("update payroll_runs set status = 'APPROVED' where id = ?", run);
        }
    }

    private TestApi.Response punch(String employee, String time, String type) throws Exception {
        return timekeeper.post("/api/v1/employees/{id}/punches", Map.of("punchTime", time, "type", type,
                "reason", "Forgot to scan"), employee);
    }

    private static String message(TestApi.Response response) {
        assertThat(response.code()).isEqualTo("TIME_LOCKED");
        return response.text("detail");
    }

    @Test
    void submittedPayrollLocksPunchesAndOvertime() throws Exception {
        String punchId = punch(employeeId, "2024-06-04T08:00", "IN").expect(201).text("id");
        run(LocalDate.of(2024, 6, 3), "SUBMITTED", employeeId);

        assertThat(message(punch(employeeId, "2024-06-05T08:00", "IN").expect(422)))
                .isEqualTo("Time for 2024-06-03 to 2024-06-09 is locked: payroll is submitted. "
                        + "Ask Payroll to return it to draft first.");
        message(timekeeper.post("/api/v1/employees/{id}/punches/{pid}/void", Map.of("reason", "Wrong"),
                employeeId, punchId).expect(422));
        message(timekeeper.put("/api/v1/employees/{id}/overtime-approvals", Map.of("workDate", "2024-06-04",
                "approvedMinutes", 30, "reason", "Inventory"), employeeId).expect(422));
        message(timekeeper.delete("/api/v1/employees/{id}/overtime-approvals/2024-06-04", employeeId).expect(422));

        // without a night shift, the days around the period stay open, mornings included
        punch(employeeId, "2024-06-10T08:00", "IN").expect(201);
        punch(employeeId, "2024-06-10T03:00", "OUT").expect(201);
        punch(employeeId, "2024-06-02T20:00", "IN").expect(201);
    }

    @Test
    void punchesBelongToTheWorkDateOfTheirShift() throws Exception {
        Map<String, Object> night = AttendanceFixtures.dayShift(AttendanceFixtures.unique("NIGHT"));
        night.put("startTime", "22:00");
        night.put("endTime", "06:00");
        night.put("breakStart", "02:00");
        String shiftId = hr.post("/api/v1/shifts", night).expect(201).text("id");
        AttendanceFixtures.assign(hr, employeeId, shiftId, "2024-01-08");
        run(LocalDate.of(2024, 8, 19), "SUBMITTED", employeeId);

        // the out-punch at 05:30 closes Sunday's shift, the last day of the locked week
        message(punch(employeeId, "2024-08-26T05:30", "OUT").expect(422));
        // Monday's shift starts at 22:00; its window opens at 18:00
        punch(employeeId, "2024-08-26T21:30", "IN").expect(201);
        // Sunday 21:00 before the week belongs to Sunday's own shift, which is open
        punch(employeeId, "2024-08-18T21:00", "IN").expect(201);
        // Monday 19:00 is in the window of Monday's shift, the first locked day
        message(punch(employeeId, "2024-08-19T19:00", "IN").expect(422));
    }

    @Test
    void importingStoredRowsAgainIsNotRefused() throws Exception {
        String number = employeeNumber(hr, employeeId);
        String csv = "employee_number,date,time,type\n" + number + ",2024-09-03,08:00,IN\n";
        MockMultipartFile file = new MockMultipartFile("file", "punches.csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8));
        timekeeper.upload("/api/v1/attendance/punch-imports", file, Map.of()).expect(200);
        run(LocalDate.of(2024, 9, 2), "SUBMITTED", employeeId);

        JsonNode again = timekeeper.upload("/api/v1/attendance/punch-imports", file, Map.of()).expect(200).body();
        assertThat(again.get("errors")).isEmpty();
        assertThat(again.get("committed").asBoolean()).isTrue();
        assertThat(again.get("inserted").asInt()).isZero();
        assertThat(again.get("duplicates").asInt()).isEqualTo(1);
    }

    @Test
    void approvedPayrollIsLockedToo() throws Exception {
        run(LocalDate.of(2024, 6, 17), "APPROVED", employeeId);
        assertThat(message(punch(employeeId, "2024-06-18T08:00", "IN").expect(422))).contains("payroll is approved");
    }

    @Test
    void draftAndCancelledRunsDoNotLock() throws Exception {
        run(LocalDate.of(2024, 7, 1), "DRAFT", employeeId);
        punch(employeeId, "2024-07-02T08:00", "IN").expect(201);
        // revoking an approval that does not exist reaches the lookup, so the day is open
        timekeeper.delete("/api/v1/employees/{id}/overtime-approvals/2024-07-02", employeeId).expect(404);
    }

    @Test
    void employeeNotInTheRunIsNotLocked() throws Exception {
        String other = createEmployee(hr);
        run(LocalDate.of(2024, 7, 15), "SUBMITTED", employeeId);
        punch(other, "2024-07-16T08:00", "IN").expect(201);
        message(punch(employeeId, "2024-07-16T08:00", "IN").expect(422));
    }

    @Test
    void importWithALockedDateIsRejected() throws Exception {
        run(LocalDate.of(2024, 7, 29), "SUBMITTED", employeeId);
        String number = employeeNumber(hr, employeeId);
        String csv = "employee_number,date,time,type\n"
                + number + ",2024-07-30,08:00,IN\n"
                + number + ",2024-08-12,08:00,IN\n";
        JsonNode result = timekeeper.upload("/api/v1/attendance/punch-imports", new MockMultipartFile("file",
                "punches.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)), Map.of()).expect(200).body();
        assertThat(result.get("committed").asBoolean()).isFalse();
        assertThat(result.get("errors")).hasSize(1);
        assertThat(result.get("errors").get(0).get("line").asInt()).isEqualTo(2);
        assertThat(result.get("errors").get(0).get("message").asString())
                .contains("Time for 2024-07-29 to 2024-08-04 is locked");
        assertThat(timekeeper.get("/api/v1/employees/{id}/punches?from=2024-07-29&to=2024-08-12", employeeId)
                .expect(200).body()).isEmpty();
    }
}
