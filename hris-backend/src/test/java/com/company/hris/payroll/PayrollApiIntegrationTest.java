package com.company.hris.payroll;

import static com.company.hris.attendance.AttendanceFixtures.createDayShift;
import static com.company.hris.attendance.AttendanceFixtures.punch;
import static com.company.hris.attendance.AttendanceFixtures.unique;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.company.hris.support.IntegrationTest;
import com.company.hris.support.TestApi;
import com.company.hris.support.TestUsers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * One payroll cycle for one monthly-rated employee hired in 2022, a year no other test uses: the steps
 * run in order and build on each other. 26,100 a month at 261 days is 1,200 a day and 2.50 a minute.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PayrollApiIntegrationTest extends IntegrationTest {

    static final LocalDate HIRED = LocalDate.of(2022, 1, 3);

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @Autowired
    TestUsers testUsers;
    @Autowired
    JdbcTemplate jdbc;

    TestApi hr;
    TestApi payroll;
    TestApi timekeeper;
    TestApi accounting;
    TestApi accounting2;
    TestApi admin;
    String employeeId;
    String loanId;
    String februaryRun;

    @BeforeAll
    void setUp() throws Exception {
        hr = TestApi.signIn(mvc, json, testUsers.create("HR"), TestUsers.PASSWORD);
        payroll = TestApi.signIn(mvc, json, testUsers.create("PAYROLL"), TestUsers.PASSWORD);
        timekeeper = TestApi.signIn(mvc, json, testUsers.create("TIMEKEEPING"), TestUsers.PASSWORD);
        accounting = TestApi.signIn(mvc, json, testUsers.create("ACCOUNTING"), TestUsers.PASSWORD);
        accounting2 = TestApi.signIn(mvc, json, testUsers.create("ACCOUNTING"), TestUsers.PASSWORD);
        admin = TestApi.signIn(mvc, json, testUsers.create("ADMIN"), TestUsers.PASSWORD);
        employeeId = createEmployee(hr, HIRED);
        hr.post("/api/v1/employees/{id}/compensation", Map.of("rateType", "MONTHLY", "amount", "26100.00",
                "effectiveFrom", HIRED.toString(), "reason", "Starting rate"), employeeId).expect(201);
        hr.post("/api/v1/employees/{id}/schedules", Map.of("shiftId", createDayShift(hr),
                "restDays", List.of("SATURDAY", "SUNDAY"), "effectiveFrom", HIRED.toString(),
                "reason", "Initial schedule"), employeeId).expect(201);
    }

    @Test
    @Order(1)
    void settingsAndTablesMustBeEnteredBeforeComputing() throws Exception {
        JsonNode run = create("SEMI_MONTHLY", "2022-01-01", "2022-01-15", "2022-01-20", "HALF");
        assertThat(run.get("status").asString()).isEqualTo("DRAFT");
        String id = run.get("id").asString();
        assertThat(payroll.post("/api/v1/payroll-runs/{id}/compute", version(run), id).expect(422).code())
                .isEqualTo("PAYROLL_SETTINGS_REQUIRED");

        JsonNode settings = accounting.get("/api/v1/payroll/settings").expect(200).body();
        assertThat(settings.get("workDaysPerYear").isNull()).isTrue();
        assertThat(settings.get("regularHolidayRate").decimalValue()).isEqualByComparingTo("2.00");
        Map<String, Object> update = settings(settings.get("version").asLong(), false);
        payroll.put("/api/v1/payroll/settings", update).expect(403);
        accounting.put("/api/v1/payroll/settings", update).expect(200);
        assertThat(accounting.put("/api/v1/payroll/settings", update).expect(409).code())
                .isEqualTo("CONCURRENT_UPDATE");

        assertThat(payroll.post("/api/v1/payroll-runs/{id}/compute", version(run), id).expect(422).code())
                .isEqualTo("CONTRIBUTION_TABLE_MISSING");

        payroll.post("/api/v1/payroll/contribution-tables", sss("2020-01-01")).expect(403);
        Map<String, Object> gap = sss("2020-01-01");
        gap.put("brackets", List.of(contribution("0", "100", "0", "0", "0", "0", "0", null, null),
                contribution("200", null, "0", "0", "0", "0", "0", null, null)));
        assertThat(accounting.post("/api/v1/payroll/contribution-tables", gap).expect(422).code())
                .isEqualTo("INVALID_BRACKETS");
        accounting.post("/api/v1/payroll/contribution-tables", sss("2020-01-01")).expect(201);
        assertThat(accounting.post("/api/v1/payroll/contribution-tables", sss("2020-01-01")).expect(422).code())
                .isEqualTo("TABLE_DATE_TAKEN");
        accounting.post("/api/v1/payroll/contribution-tables", table("PHILHEALTH", List.of(
                contribution("0", null, "0", "0", "0", "0.025", "0.025", "10000", "100000")))).expect(201);
        accounting.post("/api/v1/payroll/contribution-tables", table("PAGIBIG", List.of(
                contribution("0", "1500", "0", "0", "0", "0.01", "0.02", null, null),
                contribution("1500.01", null, "0", "0", "0", "0.02", "0.02", null, "10000")))).expect(201);

        assertThat(payroll.post("/api/v1/payroll-runs/{id}/compute", version(run), id).expect(422).code())
                .isEqualTo("TAX_TABLE_MISSING");
        accounting.post("/api/v1/payroll/tax-tables", Map.of("frequency", "SEMI_MONTHLY",
                "effectiveFrom", "2020-01-01", "source", "Test semi-monthly table", "brackets", List.of(
                        tax("0", "10417", "0", "0", "0"),
                        tax("10417.01", "16666.99", "0", "0.15", "10417"),
                        tax("16667", null, "937.50", "0.20", "16667")))).expect(201);
        assertThat(accounting.get("/api/v1/payroll/tax-tables").expect(200).body()).hasSize(1);

        JsonNode computed = payroll.post("/api/v1/payroll-runs/{id}/compute", version(run), id).expect(200).body();
        assertThat(computed.get("computedAt").isNull()).isFalse();

        assertThat(payroll.post("/api/v1/payroll-runs/{id}/cancel", action(null, computed), id).expect(422).code())
                .isEqualTo("NOTE_REQUIRED");
        JsonNode cancelled = payroll.post("/api/v1/payroll-runs/{id}/cancel", action("Test period", computed), id)
                .expect(200).body();
        assertThat(cancelled.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(payroll.post("/api/v1/payroll-runs/{id}/compute", version(cancelled), id).expect(422).code())
                .isEqualTo("PAYROLL_CANCELLED");
    }

    @Test
    @Order(2)
    void payrollIsComputedFromTheTimeRecordAndFinalized() throws Exception {
        LocalDate start = LocalDate.of(2022, 2, 1);
        LocalDate end = LocalDate.of(2022, 2, 15);
        LocalDate absent = LocalDate.of(2022, 2, 8);
        LocalDate late = LocalDate.of(2022, 2, 9);
        LocalDate overtime = LocalDate.of(2022, 2, 10);
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY || d.equals(absent)) {
                continue;
            }
            punch(timekeeper, employeeId, d + (d.equals(late) ? "T08:30" : "T07:55"), "IN");
            punch(timekeeper, employeeId, d + (d.equals(overtime) ? "T18:30" : "T17:05"), "OUT");
        }
        assertThat(timekeeper.put("/api/v1/employees/{id}/overtime-approvals", Map.of("workDate", overtime.toString(),
                "approvedMinutes", 120, "reason", "Month-end closing"), employeeId).expect(422).code())
                .isEqualTo("OVERTIME_EXCEEDS_RECORD");
        timekeeper.put("/api/v1/employees/{id}/overtime-approvals", Map.of("workDate", overtime.toString(),
                "approvedMinutes", 60, "reason", "Month-end closing"), employeeId).expect(200);

        JsonNode run = create("SEMI_MONTHLY", start.toString(), end.toString(), "2022-02-15", "HALF");
        februaryRun = run.get("id").asString();
        run = payroll.post("/api/v1/payroll-runs/{id}/compute", version(run), februaryRun).expect(200).body();

        JsonNode detail = detail(februaryRun);
        assertThat(detail.get("rateType").asString()).isEqualTo("MONTHLY");
        assertThat(detail.get("dailyRate").decimalValue()).isEqualByComparingTo("1200");
        assertThat(detail.get("daysAbsent").decimalValue()).isEqualByComparingTo("1");
        assertThat(detail.get("lateUndertimeMinutes").asInt()).isEqualTo(30);
        assertThat(detail.get("overtimeMinutes").asInt()).isEqualTo(60);
        assertThat(line(detail, "BASIC")).isEqualByComparingTo("13050.00");
        assertThat(line(detail, "ABSENCES")).isEqualByComparingTo("-1200.00");
        assertThat(line(detail, "LATE_UNDERTIME")).isEqualByComparingTo("-75.00");
        assertThat(line(detail, "OVERTIME")).isEqualByComparingTo("187.50");
        assertThat(detail.get("grossPay").decimalValue()).isEqualByComparingTo("11962.50");
        // half of SSS 1,300 + PhilHealth 652.50 + Pag-IBIG 200
        assertThat(line(detail, "SSS_EE")).isEqualByComparingTo("650.00");
        assertThat(line(detail, "PHILHEALTH_EE")).isEqualByComparingTo("326.25");
        assertThat(line(detail, "PAGIBIG_EE")).isEqualByComparingTo("100.00");
        assertThat(line(detail, "SSS_EC")).isEqualByComparingTo("15.00");
        // (11,962.50 - 1,076.25 - 10,417) x 15%
        assertThat(detail.get("withholdingTax").decimalValue()).isEqualByComparingTo("70.39");
        assertThat(detail.get("netPay").decimalValue()).isEqualByComparingTo("10815.86");

        // one-time items recompute the employee at once
        JsonNode bonus = payroll.post("/api/v1/payroll-runs/{id}/items", runItem("EARNING", "Performance bonus", "1000",
                true), februaryRun).expect(201).body();
        assertThat(detail(februaryRun).get("netPay").decimalValue()).isEqualByComparingTo("11665.86");
        String uniform = payroll.post("/api/v1/payroll-runs/{id}/items", runItem("DEDUCTION", "Uniform", "99999", false),
                februaryRun).expect(201).text("id");
        assertThat(detail(februaryRun).get("warnings").toString()).contains("Net pay is negative");
        run = payroll.get("/api/v1/payroll-runs/{id}", februaryRun).expect(200).body();
        assertThat(payroll.post("/api/v1/payroll-runs/{id}/submit", version(run), februaryRun).expect(422).code())
                .isEqualTo("NEGATIVE_NET_PAY");
        payroll.delete("/api/v1/payroll-runs/{id}/items/{item}", februaryRun, uniform).expect(204);
        assertThat(payroll.get("/api/v1/payroll-runs/{id}/items", februaryRun).expect(200).body()).hasSize(1);
        assertThat(bonus.get("reason").asString()).isEqualTo("Recognition");

        loanId = payroll.post("/api/v1/employees/{id}/loans", Map.of("loanType", "SSS_SALARY", "description",
                "SSS salary loan", "principal", "1500", "amortization", "1000", "startDate", "2022-02-01"), employeeId)
                .expect(201).text("id");

        // submitting recomputes, so the loan is deducted
        run = payroll.get("/api/v1/payroll-runs/{id}", februaryRun).expect(200).body();
        run = payroll.post("/api/v1/payroll-runs/{id}/submit", version(run), februaryRun).expect(200).body();
        assertThat(run.get("status").asString()).isEqualTo("SUBMITTED");
        // the time in a submitted payroll is locked until the payroll is returned to draft
        TestApi.Response locked = timekeeper.post("/api/v1/employees/{id}/punches", Map.of("punchTime",
                "2022-02-07T12:00", "type", "IN", "reason", "Late entry"), employeeId).expect(422);
        assertThat(locked.code()).isEqualTo("TIME_LOCKED");
        assertThat(locked.text("detail")).isEqualTo("Time for 2022-02-01 to 2022-02-15 is locked: payroll is "
                + "submitted. Ask Payroll to return it to draft first.");
        detail = detail(februaryRun);
        assertThat(line(detail, "LOAN")).isEqualByComparingTo("1000.00");
        assertThat(detail.get("netPay").decimalValue()).isEqualByComparingTo("10665.86");
        assertThat(payroll.post("/api/v1/payroll-runs/{id}/items", runItem("EARNING", "Late bonus", "1", true),
                februaryRun).expect(422).code()).isEqualTo("PAYROLL_SUBMITTED");
        payroll.post("/api/v1/payroll-runs/{id}/approve", action(null, run), februaryRun).expect(403);

        // the preparer takes it back, then an administrator submits; a separate approver is required now
        run = payroll.post("/api/v1/payroll-runs/{id}/return", action("Recheck the loan", run), februaryRun)
                .expect(200).body();
        assertThat(run.get("status").asString()).isEqualTo("DRAFT");
        timekeeper.delete("/api/v1/employees/{id}/overtime-approvals/2022-02-07", employeeId).expect(404);
        JsonNode settings = accounting.get("/api/v1/payroll/settings").expect(200).body();
        accounting.put("/api/v1/payroll/settings", settings(settings.get("version").asLong(), true)).expect(200);
        accounting.post("/api/v1/payroll-runs/{id}/submit", action("Checked", run), februaryRun).expect(403);
        run = admin.post("/api/v1/payroll-runs/{id}/submit", action("Checked", run), februaryRun)
                .expect(200).body();
        assertThat(admin.post("/api/v1/payroll-runs/{id}/approve", action(null, run), februaryRun)
                .expect(422).code()).isEqualTo("SAME_APPROVER");
        run = accounting2.post("/api/v1/payroll-runs/{id}/approve", action("Approved", run), februaryRun)
                .expect(200).body();
        assertThat(run.get("status").asString()).isEqualTo("APPROVED");
        payroll.post("/api/v1/payroll-runs/{id}/return", action("Not mine to return", run), februaryRun).expect(403);
        payroll.post("/api/v1/payroll-runs/{id}/finalize", action(null, run), februaryRun).expect(403);
        run = accounting2.post("/api/v1/payroll-runs/{id}/finalize", action(null, run), februaryRun)
                .expect(200).body();
        assertThat(run.get("status").asString()).isEqualTo("FINALIZED");
        assertThat(timekeeper.post("/api/v1/employees/{id}/punches", Map.of("punchTime", "2022-02-07T12:00",
                "type", "IN", "reason", "Late entry"), employeeId).expect(422).text("detail"))
                .isEqualTo("Time for 2022-02-01 to 2022-02-15 is locked: payroll is finalized. "
                        + "Enter a correction as an adjustment in the next payroll.");
        assertThat(run.get("finalizedBy").isNull()).isFalse();
        assertThat(run.get("employeeCount").asInt()).isGreaterThanOrEqualTo(1);

        // finalized results never change, through the API or directly in the database
        assertThat(payroll.post("/api/v1/payroll-runs/{id}/compute", version(run), februaryRun).expect(422).code())
                .isEqualTo("PAYROLL_FINALIZED");
        assertThatThrownBy(() -> jdbc.update("update payroll_details set net_pay = 0 where run_id = ?::uuid",
                februaryRun)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("update payroll_runs set total_net = 0 where id = ?::uuid",
                februaryRun)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("delete from payroll_approvals where run_id = ?::uuid",
                februaryRun)).isInstanceOf(DataAccessException.class);

        JsonNode loan = payroll.get("/api/v1/employees/{id}/loans", employeeId).expect(200).body().get(0);
        assertThat(loan.get("paid").decimalValue()).isEqualByComparingTo("1000");
        assertThat(loan.get("balance").decimalValue()).isEqualByComparingTo("500");

        List<String> trail = new ArrayList<>();
        payroll.get("/api/v1/payroll-runs/{id}/approvals", februaryRun).expect(200).body()
                .forEach(a -> trail.add(a.get("action").asString()));
        assertThat(trail).containsSubsequence("CREATED", "COMPUTED", "SUBMITTED", "RETURNED", "SUBMITTED",
                "APPROVED", "FINALIZED");
    }

    @Test
    @Order(3)
    void payslipsNeedTheCompanyProfile() throws Exception {
        assertThat(payroll.get("/api/v1/payroll-runs/{id}/payslips?employeeId=" + employeeId, februaryRun)
                .expect(422).code()).isEqualTo("COMPANY_PROFILE_REQUIRED");
        Map<String, Object> profile = new HashMap<>();
        profile.put("registeredName", "Test Company Inc.");
        profile.put("addressLine", "1 Test Street");
        profile.put("city", "Cebu City");
        profile.put("tin", "000-000-000-000");
        hr.put("/api/v1/company-profile", profile).expect(403);
        admin.put("/api/v1/company-profile", profile).expect(200);
        assertThat(hr.get("/api/v1/company-profile").expect(200).body().get("registeredName").asString())
                .isEqualTo("Test Company Inc.");

        TestApi.Response pdf = payroll.get("/api/v1/payroll-runs/{id}/payslips?employeeId=" + employeeId, februaryRun)
                .expect(200);
        assertThat(new String(pdf.bytes(), 0, 5)).isEqualTo("%PDF-");
        assertThat(pdf.bytes().length).isGreaterThan(1000);
        payroll.get("/api/v1/payroll-runs/{id}/payslips", februaryRun).expect(200);
    }

    @Test
    @Order(4)
    void theSecondCutoffDeductsTheMonthsRemainderAndTheLoanBalance() throws Exception {
        JsonNode run = create("SEMI_MONTHLY", "2022-02-16", "2022-02-28", "2022-02-28", "REMAINDER");
        String id = run.get("id").asString();
        payroll.post("/api/v1/payroll-runs/{id}/compute", version(run), id).expect(200);
        JsonNode detail = detail(id);
        // no punches in this cutoff: 9 work days absent at 1,200 out of the 13,050 share
        assertThat(line(detail, "ABSENCES")).isEqualByComparingTo("-10800.00");
        assertThat(detail.get("grossPay").decimalValue()).isEqualByComparingTo("2250.00");
        // the month's SSS is 1,300; the finalized first cutoff deducted 650
        assertThat(line(detail, "SSS_EE")).isEqualByComparingTo("650.00");
        assertThat(line(detail, "SSS_ER")).isEqualByComparingTo("1300.00");
        assertThat(line(detail, "PHILHEALTH_EE")).isEqualByComparingTo("326.25");
        assertThat(line(detail, "PAGIBIG_EE")).isEqualByComparingTo("100.00");
        // the loan's balance, not the full amortization
        assertThat(line(detail, "LOAN")).isEqualByComparingTo("500.00");
        assertThat(detail.get("netPay").decimalValue()).isEqualByComparingTo("673.75");

        run = payroll.get("/api/v1/payroll-runs/{id}", id).expect(200).body();
        payroll.post("/api/v1/payroll-runs/{id}/cancel", action("Test only", run), id).expect(200);
    }

    @Test
    @Order(5)
    void periodsAreCheckedAndPaidInDateOrder() throws Exception {
        assertThat(payroll.post("/api/v1/payroll-runs", period("WEEKLY", "2022-03-07", "2022-03-12", "2022-03-12", "NONE"))
                .expect(422).code()).isEqualTo("INVALID_PERIOD");
        assertThat(payroll.post("/api/v1/payroll-runs", period("SEMI_MONTHLY", "2022-02-10", "2022-02-24", "2022-02-25",
                "HALF")).expect(422).code()).isEqualTo("PERIOD_OVERLAP");
        // the cancelled second cutoff's dates are free again
        JsonNode again = create("SEMI_MONTHLY", "2022-02-16", "2022-02-28", "2022-02-28", "REMAINDER");
        JsonNode later = create("SEMI_MONTHLY", "2022-03-01", "2022-03-15", "2022-03-15", "HALF");
        assertThat(payroll.post("/api/v1/payroll-runs/{id}/submit", version(later), later.get("id").asString())
                .expect(422).code()).isEqualTo("EARLIER_PAYROLL_OPEN");
        payroll.post("/api/v1/payroll-runs/{id}/cancel", action("Test only", later), later.get("id").asString())
                .expect(200);
        payroll.post("/api/v1/payroll-runs/{id}/cancel", action("Test only", again), again.get("id").asString())
                .expect(200);

        List<String> statuses = new ArrayList<>();
        payroll.get("/api/v1/payroll-runs?from=2022-01-01&to=2022-12-31").expect(200).body()
                .forEach(r -> statuses.add(r.get("status").asString()));
        assertThat(statuses).contains("FINALIZED", "CANCELLED").doesNotContain("DRAFT");
    }

    @Test
    @Order(6)
    void tablesUsedByAComputedPayrollCannotChange() throws Exception {
        assertThat(accounting.post("/api/v1/payroll/contribution-tables", sss("2022-02-10")).expect(422).code())
                .isEqualTo("TABLE_IN_USE");
        String future = accounting.post("/api/v1/payroll/contribution-tables", sss("2030-01-01")).expect(201)
                .text("id");
        JsonNode tables = accounting.get("/api/v1/payroll/contribution-tables").expect(200).body();
        String current = null;
        for (JsonNode t : tables) {
            if (t.get("type").asString().equals("SSS") && t.get("effectiveFrom").asString().equals("2020-01-01")) {
                assertThat(t.get("effectiveTo").asString()).isEqualTo("2029-12-31");
                current = t.get("id").asString();
            }
        }
        assertThat(accounting.delete("/api/v1/payroll/contribution-tables/{id}", current).expect(422).code())
                .isEqualTo("TABLE_NOT_LATEST");
        accounting.delete("/api/v1/payroll/contribution-tables/{id}", future).expect(204);
        assertThat(accounting.delete("/api/v1/payroll/contribution-tables/{id}", current).expect(422).code())
                .isEqualTo("TABLE_IN_USE");
        for (JsonNode t : accounting.get("/api/v1/payroll/contribution-tables").expect(200).body()) {
            if (t.get("id").asString().equals(current)) {
                assertThat(t.get("effectiveTo").isNull()).isTrue();
            }
        }
    }

    @Test
    @Order(7)
    void reportsReadTheFinalizedPayroll() throws Exception {
        String number = hr.get("/api/v1/employees/{id}", employeeId).expect(200).body().get("employeeNumber").asString();

        JsonNode register = accounting.get("/api/v1/reports/payroll-register?runId=" + februaryRun).expect(200).body();
        assertThat(register.get("title").asString()).isEqualTo("Payroll Register");
        assertThat(register.get("subtitle").toString()).doesNotContain("NOT FINAL");
        JsonNode row = row(register, number);
        // basic, time deductions, OT, items, gross, SSS, PhilHealth, Pag-IBIG, tax, loans, other, net
        assertThat(row.get(3).asString()).isEqualTo("13,050.00");
        assertThat(row.get(4).asString()).isEqualTo("-1,275.00");
        assertThat(row.get(5).asString()).isEqualTo("187.50");
        assertThat(row.get(6).asString()).isEqualTo("1,000.00");
        assertThat(row.get(7).asString()).isEqualTo("12,962.50");
        assertThat(row.get(8).asString()).isEqualTo("650.00");
        assertThat(row.get(12).asString()).isEqualTo("1,000.00");
        assertThat(row.get(14).asString()).isEqualTo("10,665.86");
        assertThat(register.get("totals").get(0).asString()).isEqualTo("Total");

        JsonNode summary = accounting.get("/api/v1/reports/payroll-summary?runId=" + februaryRun).expect(200).body();
        assertThat(summary.get("rows").toString()).contains("Performance bonus", "Net pay");

        // 13th month: (13,050 basic - 1,200 absences - 75 late) / 12
        JsonNode thirteenth = accounting.get("/api/v1/reports/thirteenth-month?year=2022").expect(200).body();
        assertThat(row(thirteenth, number).get(4).asString()).isEqualTo("11,775.00");
        assertThat(row(thirteenth, number).get(5).asString()).isEqualTo("981.25");
        assertThat(accounting.get("/api/v1/reports/thirteenth-month?year=1999").expect(422).code())
                .isEqualTo("INVALID_FILTER");

        JsonNode sss = accounting.get("/api/v1/reports/contributions?month=2022-02&type=SSS").expect(200).body();
        JsonNode sssRow = row(sss, number);
        assertThat(sssRow.get(2).asString()).isEqualTo("MISSING");
        assertThat(sssRow.get(4).asString()).isEqualTo("650.00");
        assertThat(accounting.get("/api/v1/reports/contributions?month=2022-02&type=TIN").expect(422).code())
                .isEqualTo("INVALID_FILTER");

        JsonNode expenses = accounting.get("/api/v1/reports/payroll-expenses?year=2022").expect(200).body();
        assertThat(expenses.get("rows")).hasSize(12);
        assertThat(expenses.get("rows").get(1).get(1).asString()).isEqualTo("1");
        assertThat(expenses.get("rows").get(0).get(1).asString()).isEqualTo("0");

        // payroll reports need PAYROLL_READ; employees cannot see them
        TestApi employee = TestApi.signIn(mvc, json, testUsers.create("EMPLOYEE"), TestUsers.PASSWORD);
        employee.get("/api/v1/reports/payroll-register?runId=" + februaryRun).expect(403);
        employee.get("/api/v1/reports/thirteenth-month?year=2022").expect(403);

        // Excel keeps numbers as numbers; the export is audited
        TestApi.Response xlsx = accounting.get("/api/v1/reports/payroll-register?runId=" + februaryRun
                + "&format=xlsx").expect(200);
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(xlsx.bytes()))) {
            var sheet = book.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Test Company Inc.");
            boolean found = false;
            for (var r : sheet) {
                if (r.getCell(0) != null && number.equals(r.getCell(0).toString())) {
                    assertThat(r.getCell(14).getNumericCellValue()).isEqualTo(10665.86);
                    found = true;
                }
            }
            assertThat(found).isTrue();
        }
        Integer audited = jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'REPORT_EXPORTED' "
                + "AND details ->> 'report' = 'payroll-register' AND details ->> 'format' = 'xlsx'", Integer.class);
        assertThat(audited).isGreaterThanOrEqualTo(1);

        TestApi.Response pdf = accounting.get("/api/v1/reports/payroll-register?runId=" + februaryRun
                + "&format=pdf").expect(200);
        assertThat(new String(pdf.bytes(), 0, 5)).isEqualTo("%PDF-");
        String text = new com.lowagie.text.pdf.parser.PdfTextExtractor(new com.lowagie.text.pdf.PdfReader(pdf.bytes()))
                .getTextFromPage(1);
        assertThat(text).contains("Payroll Register", "Test Company Inc.", number, "10,665.86");
        assertThat(accounting.get("/api/v1/reports/payroll-register?runId=" + februaryRun + "&format=csv")
                .expect(422).code()).isEqualTo("INVALID_FORMAT");
    }

    static JsonNode row(JsonNode report, String firstCell) {
        for (JsonNode row : report.get("rows")) {
            if (row.get(0).asString().equals(firstCell)) {
                return row;
            }
        }
        throw new AssertionError(firstCell + " not in " + report.get("rows"));
    }

    // ------------------------------------------------------------------ helpers

    static String createEmployee(TestApi api, LocalDate hired) throws Exception {
        String code = unique("D");
        String departmentId = api.post("/api/v1/departments", Map.of("code", code, "name", "Department " + code,
                "active", true)).expect(201).text("id");
        String positionId = api.post("/api/v1/positions", Map.of("departmentId", departmentId, "title", "Analyst",
                "active", true)).expect(201).text("id");
        Map<String, Object> personal = new HashMap<>();
        personal.put("firstName", "Maria");
        personal.put("lastName", unique("Santos"));
        personal.put("birthDate", "1992-04-11");
        personal.put("sex", "FEMALE");
        personal.put("civilStatus", "SINGLE");
        Map<String, Object> employment = new HashMap<>();
        employment.put("hireDate", hired.toString());
        employment.put("departmentId", departmentId);
        employment.put("positionId", positionId);
        employment.put("employmentType", "REGULAR");
        return api.post("/api/v1/employees", Map.of("personal", personal, "employment", employment))
                .expect(201).text("id");
    }

    JsonNode create(String frequency, String start, String end, String payDate, String portion) throws Exception {
        return payroll.post("/api/v1/payroll-runs", period(frequency, start, end, payDate, portion)).expect(201).body();
    }

    static Map<String, Object> period(String frequency, String start, String end, String payDate, String portion) {
        return Map.of("frequency", frequency, "startDate", start, "endDate", end, "payDate", payDate,
                "contributionPortion", portion);
    }

    JsonNode detail(String runId) throws Exception {
        for (JsonNode d : payroll.get("/api/v1/payroll-runs/{id}/details", runId).expect(200).body()) {
            if (d.get("employeeId").asString().equals(employeeId)) {
                return payroll.get("/api/v1/payroll-runs/{id}/details/{detail}", runId, d.get("id").asString())
                        .expect(200).body();
            }
        }
        throw new AssertionError("no detail for the employee");
    }

    static BigDecimal line(JsonNode detail, String code) {
        for (JsonNode l : detail.get("lines")) {
            if (l.get("code").asString().equals(code)) {
                return l.get("amount").decimalValue();
            }
        }
        throw new AssertionError("no line " + code + " in " + detail.get("lines"));
    }

    Map<String, Object> runItem(String kind, String label, String amount, boolean taxable) {
        return Map.of("employeeId", employeeId, "kind", kind, "label", label, "amount", amount, "taxable", taxable,
                "reason", "Recognition");
    }

    static Map<String, Object> version(JsonNode run) {
        return action(null, run);
    }

    static Map<String, Object> action(String note, JsonNode run) {
        Map<String, Object> body = new HashMap<>();
        body.put("note", note);
        body.put("version", run.get("version").asLong());
        return body;
    }

    static Map<String, Object> settings(long version, boolean separateApprover) {
        Map<String, Object> s = new HashMap<>();
        s.put("workDaysPerYear", 261);
        s.put("hoursPerDay", "8");
        s.put("restDayRate", "1.30");
        s.put("specialHolidayRate", "1.30");
        s.put("specialHolidayRestRate", "1.50");
        s.put("regularHolidayRate", "2.00");
        s.put("regularHolidayRestRate", "2.60");
        s.put("overtimeRate", "1.25");
        s.put("overtimePremiumRate", "1.30");
        s.put("nightDifferentialRate", "0.10");
        s.put("requireSeparateApprover", separateApprover);
        s.put("version", version);
        return s;
    }

    static Map<String, Object> sss(String from) {
        Map<String, Object> table = table("SSS", List.of(
                contribution("0", "25999.99", "1000", "2000", "10", "0", "0", null, null),
                contribution("26000", null, "1300", "2600", "30", "0", "0", null, null)));
        table.put("effectiveFrom", from);
        return table;
    }

    static Map<String, Object> table(String type, List<Map<String, Object>> brackets) {
        Map<String, Object> table = new HashMap<>();
        table.put("type", type);
        table.put("effectiveFrom", "2020-01-01");
        table.put("source", "Test table");
        table.put("brackets", brackets);
        return table;
    }

    static Map<String, Object> contribution(String lower, String upper, String ee, String er, String ec,
                                            String eeRate, String erRate, String floor, String ceiling) {
        Map<String, Object> b = new HashMap<>();
        b.put("lowerBound", lower);
        b.put("upperBound", upper);
        b.put("employeeFixed", ee);
        b.put("employerFixed", er);
        b.put("ecFixed", ec);
        b.put("employeeRate", eeRate);
        b.put("employerRate", erRate);
        b.put("baseFloor", floor);
        b.put("baseCeiling", ceiling);
        return b;
    }

    static Map<String, Object> tax(String lower, String upper, String base, String rate, String over) {
        Map<String, Object> b = new HashMap<>();
        b.put("lowerBound", lower);
        b.put("upperBound", upper);
        b.put("baseTax", base);
        b.put("rate", rate);
        b.put("excessOver", over);
        return b;
    }
}
