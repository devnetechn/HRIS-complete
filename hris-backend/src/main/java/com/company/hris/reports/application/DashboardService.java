package com.company.hris.reports.application;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.attendance.application.DtrService;
import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.attendance.DtrStatus;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.dashboard.DashboardResponse;
import com.company.hris.contracts.dashboard.DashboardResponse.Activity;
import com.company.hris.contracts.dashboard.DashboardResponse.Attendance;
import com.company.hris.contracts.dashboard.DashboardResponse.AttendanceDay;
import com.company.hris.contracts.dashboard.DashboardResponse.DepartmentCount;
import com.company.hris.contracts.dashboard.DashboardResponse.Headcount;
import com.company.hris.contracts.dashboard.DashboardResponse.MonthCost;
import com.company.hris.contracts.dashboard.DashboardResponse.Payroll;
import com.company.hris.contracts.dashboard.DashboardResponse.PayrollRef;
import com.company.hris.contracts.dashboard.DashboardResponse.Pending;
import com.company.hris.employee.application.EmployeeDirectory;
import com.company.hris.security.application.CurrentUser;

/** Figures for the dashboard, each section only for users allowed to read its data. Nothing is sampled or estimated. */
@Service
public class DashboardService {

    static final int TREND_DAYS = 14;

    private final JdbcTemplate jdbc;
    private final DtrService dtr;
    private final EmployeeDirectory employees;
    private final Clock clock;

    public DashboardService(JdbcTemplate jdbc, DtrService dtr, EmployeeDirectory employees, Clock clock) {
        this.jdbc = jdbc;
        this.dtr = dtr;
        this.employees = employees;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DashboardResponse dashboard() {
        LocalDate today = LocalDate.now(clock.withZone(ReportFormat.MANILA));
        Headcount headcount = CurrentUser.hasPermission(PermissionCodes.EMPLOYEE_READ) ? headcount(today) : null;
        Attendance attendance = null;
        List<AttendanceDay> trend = null;
        if (CurrentUser.hasPermission(PermissionCodes.ATTENDANCE_READ)) {
            List<List<DtrDayResponse>> records = new ArrayList<>();
            LocalDate from = today.minusDays(TREND_DAYS - 1);
            for (EmployeeDirectory.PayrollProfile person : employees.employedDuring(from, today)) {
                records.add(dtr.dtr(person.id(), from, today).days());
            }
            trend = new ArrayList<>();
            for (int i = 0; i < TREND_DAYS; i++) {
                trend.add(day(records, i, from.plusDays(i)));
            }
            attendance = today(records, TREND_DAYS - 1);
        }
        Payroll payroll = CurrentUser.hasPermission(PermissionCodes.PAYROLL_READ) ? payroll(today) : null;
        Pending pending = pending();
        List<Activity> activity = CurrentUser.hasPermission(PermissionCodes.AUDIT_READ) ? activity() : null;
        return new DashboardResponse(today, headcount, attendance, trend, payroll, pending, activity);
    }

    private Headcount headcount(LocalDate today) {
        YearMonth month = YearMonth.from(today);
        int[] counts = new int[4];
        jdbc.query("""
                SELECT count(*) FILTER (WHERE employment_status = 'ACTIVE') AS active,
                       count(*) FILTER (WHERE employment_status = 'SUSPENDED') AS suspended,
                       count(*) FILTER (WHERE hire_date BETWEEN ? AND ?) AS hired,
                       count(*) FILTER (WHERE separation_date BETWEEN ? AND ?) AS separated
                FROM employment_details
                """, rs -> {
            counts[0] = rs.getInt("active");
            counts[1] = rs.getInt("suspended");
            counts[2] = rs.getInt("hired");
            counts[3] = rs.getInt("separated");
        }, Date.valueOf(month.atDay(1)), Date.valueOf(month.atEndOfMonth()), Date.valueOf(month.atDay(1)),
                Date.valueOf(month.atEndOfMonth()));
        List<DepartmentCount> departments = jdbc.query("""
                SELECT d.name, count(*) AS employees FROM employment_details ed
                JOIN departments d ON d.id = ed.department_id
                WHERE ed.employment_status IN ('ACTIVE', 'SUSPENDED')
                GROUP BY d.name ORDER BY count(*) DESC, d.name
                """, (rs, i) -> new DepartmentCount(rs.getString("name"), rs.getInt("employees")));
        return new Headcount(counts[0], counts[1], counts[2], counts[3], departments);
    }

    private static boolean workDay(DtrDayResponse d) {
        return switch (d.status()) {
            case PRESENT, ABSENT, INCOMPLETE, ON_LEAVE, PENDING -> true;
            default -> false;
        };
    }

    private static boolean present(DtrDayResponse d) {
        return d.status() == DtrStatus.PRESENT || d.status() == DtrStatus.REST_DAY_WORKED
                || d.status() == DtrStatus.HOLIDAY_WORKED || d.status() == DtrStatus.INCOMPLETE
                || (d.status() == DtrStatus.PENDING && d.punchCount() > 0);
    }

    private static AttendanceDay day(List<List<DtrDayResponse>> records, int index, LocalDate date) {
        int scheduled = 0;
        int present = 0;
        int absent = 0;
        int late = 0;
        int leave = 0;
        for (List<DtrDayResponse> days : records) {
            DtrDayResponse d = days.get(index);
            scheduled += workDay(d) ? 1 : 0;
            present += present(d) ? 1 : 0;
            absent += d.status() == DtrStatus.ABSENT ? 1 : 0;
            late += d.lateMinutes() > 0 ? 1 : 0;
            leave += d.status() == DtrStatus.ON_LEAVE ? 1 : 0;
        }
        return new AttendanceDay(date, scheduled, present, absent, late, leave);
    }

    private static Attendance today(List<List<DtrDayResponse>> records, int index) {
        int scheduled = 0;
        int present = 0;
        int notYetIn = 0;
        int absent = 0;
        int late = 0;
        int leave = 0;
        int rest = 0;
        for (List<DtrDayResponse> days : records) {
            DtrDayResponse d = days.get(index);
            scheduled += workDay(d) ? 1 : 0;
            present += present(d) ? 1 : 0;
            notYetIn += d.status() == DtrStatus.PENDING && d.punchCount() == 0 && d.leaveCode() == null ? 1 : 0;
            absent += d.status() == DtrStatus.ABSENT ? 1 : 0;
            late += d.lateMinutes() > 0 ? 1 : 0;
            leave += d.status() == DtrStatus.ON_LEAVE || (d.leaveCode() != null && d.punchCount() == 0) ? 1 : 0;
            rest += d.status() == DtrStatus.REST_DAY || d.status() == DtrStatus.HOLIDAY ? 1 : 0;
        }
        return new Attendance(scheduled, present, notYetIn, absent, late, leave, rest);
    }

    private Payroll payroll(LocalDate today) {
        String select = """
                SELECT r.id, p.start_date, p.end_date, p.pay_date, r.status, r.employee_count, r.total_net
                FROM payroll_runs r JOIN payroll_periods p ON p.id = r.period_id
                """;
        List<PayrollRef> next = jdbc.query(select + " WHERE r.status IN ('DRAFT', 'SUBMITTED', 'APPROVED') "
                + "ORDER BY p.start_date LIMIT 1", (rs, i) -> ref(rs));
        List<PayrollRef> last = jdbc.query(select + " WHERE r.status = 'FINALIZED' ORDER BY p.end_date DESC LIMIT 1",
                (rs, i) -> ref(rs));
        YearMonth first = YearMonth.from(today).minusMonths(5);
        Map<YearMonth, BigDecimal[]> sums = new HashMap<>();
        jdbc.query("""
                SELECT date_trunc('month', p.end_date)::date AS month, sum(r.total_gross) AS gross,
                       sum(r.total_employer) AS employer, sum(r.total_net) AS net
                FROM payroll_runs r JOIN payroll_periods p ON p.id = r.period_id
                WHERE r.status = 'FINALIZED' AND p.end_date >= ?
                GROUP BY 1
                """, rs -> {
            sums.put(YearMonth.from(rs.getDate("month").toLocalDate()), new BigDecimal[] {rs.getBigDecimal("gross"),
                    rs.getBigDecimal("employer"), rs.getBigDecimal("net")});
        }, Date.valueOf(first.atDay(1)));
        List<MonthCost> months = new ArrayList<>();
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        for (int i = 0; i < 6; i++) {
            YearMonth month = first.plusMonths(i);
            BigDecimal[] v = sums.getOrDefault(month, new BigDecimal[] {zero, zero, zero});
            months.add(new MonthCost(month.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " "
                    + month.getYear(), v[0], v[1], v[2]));
        }
        return new Payroll(next.isEmpty() ? null : next.getFirst(), last.isEmpty() ? null : last.getFirst(), months);
    }

    private static PayrollRef ref(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new PayrollRef(rs.getObject("id", UUID.class), rs.getDate("start_date").toLocalDate(),
                rs.getDate("end_date").toLocalDate(), rs.getDate("pay_date").toLocalDate(), rs.getString("status"),
                rs.getInt("employee_count"), rs.getBigDecimal("total_net"));
    }

    private Pending pending() {
        Integer leave = CurrentUser.hasPermission(PermissionCodes.LEAVE_APPROVE)
                ? jdbc.queryForObject("SELECT count(*) FROM leave_requests WHERE status = 'PENDING'", Integer.class)
                : null;
        Integer payrolls = CurrentUser.hasPermission(PermissionCodes.PAYROLL_APPROVE)
                ? jdbc.queryForObject("SELECT count(*) FROM payroll_runs WHERE status = 'SUBMITTED'", Integer.class)
                : null;
        return leave == null && payrolls == null ? null : new Pending(leave, payrolls);
    }

    private List<Activity> activity() {
        return jdbc.query("""
                SELECT occurred_at, actor_username, action, outcome FROM audit_logs
                ORDER BY occurred_at DESC LIMIT 8
                """, (rs, i) -> new Activity(rs.getTimestamp("occurred_at").toInstant(), rs.getString("actor_username"),
                rs.getString("action"), rs.getString("outcome")));
    }
}
