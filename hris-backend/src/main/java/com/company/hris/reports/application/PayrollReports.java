package com.company.hris.reports.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.common.crypto.FieldEncryptor;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.reports.domain.ReportTable;
import com.company.hris.reports.domain.ReportTable.Kind;
import com.company.hris.security.application.CurrentUser;

/**
 * Reports from stored payroll results. Register and summary work on any computed payroll (marked
 * "not final" until finalized); contribution, expense and 13th month reports count finalized payrolls
 * only, by the month of the period's last day.
 */
@Service
public class PayrollReports {

    /** Pay lines that make up basic salary for the 13th month pay (PD 851 and its rules). */
    static final Set<String> BASIC_SALARY_CODES = Set.of("BASIC", "PAID_LEAVE", "ABSENCES", "LATE_UNDERTIME",
            "UNPAID_LEAVE");

    private final JdbcTemplate jdbc;
    private final FieldEncryptor encryptor;
    private final AuditService audit;

    public PayrollReports(JdbcTemplate jdbc, FieldEncryptor encryptor, AuditService audit) {
        this.jdbc = jdbc;
        this.encryptor = encryptor;
        this.audit = audit;
    }

    private record Run(UUID id, String status, LocalDate start, LocalDate end, LocalDate payDate, String frequency) {

        String describe() {
            return ReportFormat.date(start) + " to " + ReportFormat.date(end) + ", pay date " + ReportFormat.date(payDate)
                    + ", " + PeopleReports.label(frequency).toLowerCase(Locale.ROOT).replace("semi monthly", "semi-monthly");
        }
    }

    private Run run(UUID runId) {
        List<Run> found = jdbc.query("""
                SELECT r.id, r.status, p.start_date, p.end_date, p.pay_date, p.pay_frequency, r.computed_at
                FROM payroll_runs r JOIN payroll_periods p ON p.id = r.period_id WHERE r.id = ?
                """, (rs, i) -> {
            if (rs.getTimestamp("computed_at") == null) {
                throw new BusinessRuleException("PAYROLL_NOT_COMPUTED", "The payroll has not been computed yet.");
            }
            return new Run(rs.getObject("id", UUID.class), rs.getString("status"),
                    rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate(),
                    rs.getDate("pay_date").toLocalDate(), rs.getString("pay_frequency"));
        }, runId);
        if (found.isEmpty()) {
            throw new NotFoundException("Payroll");
        }
        Run run = found.getFirst();
        if (run.status().equals("CANCELLED")) {
            throw new BusinessRuleException("PAYROLL_CANCELLED", "The payroll was cancelled.");
        }
        return run;
    }

    private static void statusNote(ReportTable table, Run run) {
        if (!run.status().equals("FINALIZED")) {
            table.subtitle("NOT FINAL: the payroll is " + PeopleReports.label(run.status()).toLowerCase(Locale.ROOT)
                    + " and can still change.");
        }
    }

    // ------------------------------------------------------------------ register

    @Transactional(readOnly = true)
    public ReportTable register(UUID runId) {
        Run run = run(runId);
        ReportTable table = new ReportTable("payroll-register", "Payroll Register").landscape()
                .subtitle(run.describe());
        statusNote(table, run);
        table.column("Employee no.", Kind.TEXT, 10).column("Name", Kind.TEXT, 20).column("Department", Kind.TEXT, 13)
                .column("Basic pay", Kind.MONEY, 10).column("Time deductions", Kind.MONEY, 10)
                .column("OT and premiums", Kind.MONEY, 10).column("Other earnings", Kind.MONEY, 10)
                .column("Gross pay", Kind.MONEY, 10).column("SSS", Kind.MONEY, 8).column("PhilHealth", Kind.MONEY, 8)
                .column("Pag-IBIG", Kind.MONEY, 8).column("Tax", Kind.MONEY, 9).column("Loans", Kind.MONEY, 9)
                .column("Other deductions", Kind.MONEY, 9).column("Net pay", Kind.MONEY, 10);
        Map<UUID, Map<String, BigDecimal>> sums = new HashMap<>();
        jdbc.query("""
                SELECT l.detail_id, l.category, l.code, sum(l.amount) AS amount
                FROM payroll_lines l JOIN payroll_details d ON d.id = l.detail_id
                WHERE d.run_id = ? GROUP BY l.detail_id, l.category, l.code
                """, rs -> {
            String bucket = bucket(rs.getString("category"), rs.getString("code"));
            if (bucket != null) {
                sums.computeIfAbsent(rs.getObject("detail_id", UUID.class), k -> new HashMap<>())
                        .merge(bucket, rs.getBigDecimal("amount"), BigDecimal::add);
            }
        }, runId);
        jdbc.query("""
                SELECT id, employee_number, employee_name, department_name, gross_pay, net_pay
                FROM payroll_details WHERE run_id = ? ORDER BY department_name, employee_name
                """, rs -> {
            Map<String, BigDecimal> s = sums.getOrDefault(rs.getObject("id", UUID.class), Map.of());
            table.row(rs.getString("employee_number"), rs.getString("employee_name"), rs.getString("department_name"),
                    get(s, "basic"), get(s, "time"), get(s, "premium"), get(s, "items"), rs.getBigDecimal("gross_pay"),
                    get(s, "SSS"), get(s, "PHILHEALTH"), get(s, "PAGIBIG"), get(s, "tax"), get(s, "loan"),
                    get(s, "other"), rs.getBigDecimal("net_pay"));
        }, runId);
        table.note("Basic pay includes paid leave and holiday pay. Time deductions are absences, late, undertime "
                + "and leave without pay. Other earnings are allowances, adjustments and one-time items. Gross pay = "
                + "basic pay + time deductions + OT and premiums + other earnings.");
        return table;
    }

    /** Which register column a pay line adds to. Employer shares are not on the register. */
    static String bucket(String category, String code) {
        return switch (category) {
            case "EARNING" -> switch (code) {
                case "BASIC", "PAID_LEAVE", "HOLIDAY_PAY" -> "basic";
                case "ABSENCES", "LATE_UNDERTIME", "UNPAID_LEAVE" -> "time";
                case "OVERTIME", "REST_DAY_WORK", "HOLIDAY_WORK", "NIGHT_DIFF" -> "premium";
                default -> "items";
            };
            case "CONTRIBUTION" -> code.substring(0, code.indexOf('_'));
            case "TAX" -> "tax";
            case "DEDUCTION" -> code.equals("LOAN") ? "loan" : "other";
            default -> null;
        };
    }

    private static BigDecimal get(Map<String, BigDecimal> sums, String key) {
        return sums.getOrDefault(key, BigDecimal.ZERO.setScale(2));
    }

    // ------------------------------------------------------------------ summary

    @Transactional(readOnly = true)
    public ReportTable summary(UUID runId) {
        Run run = run(runId);
        ReportTable table = new ReportTable("payroll-summary", "Payroll Summary").subtitle(run.describe());
        statusNote(table, run);
        table.column("Group", Kind.TEXT, 16).column("Item", Kind.TEXT, 30).column("Employees", Kind.INTEGER, 9)
                .columnNoTotal("Amount", Kind.MONEY, 14);
        Map<String, String> groups = new LinkedHashMap<>();
        groups.put("EARNING", "Earnings");
        groups.put("CONTRIBUTION", "Employee contributions");
        groups.put("TAX", "Withholding tax");
        groups.put("DEDUCTION", "Other deductions");
        groups.put("EMPLOYER", "Employer contributions");
        for (Map.Entry<String, String> group : groups.entrySet()) {
            jdbc.query("""
                    SELECT x.item, count(DISTINCT x.detail_id) AS employees, sum(x.amount) AS amount,
                           min(x.line_no) AS first_line
                    FROM (SELECT CASE WHEN l.code IN ('ALLOWANCE', 'DEDUCTION', 'ADJUSTMENT', 'LOAN') THEN l.label
                                      ELSE min(l.label) OVER (PARTITION BY l.code) END AS item,
                                 l.detail_id, l.amount, l.line_no
                          FROM payroll_lines l JOIN payroll_details d ON d.id = l.detail_id
                          WHERE d.run_id = ? AND l.category = ?) x
                    GROUP BY x.item ORDER BY first_line, x.item
                    """, rs -> {
                table.row(group.getValue(), rs.getString("item"), rs.getInt("employees"), rs.getBigDecimal("amount"));
            }, runId, group.getKey());
        }
        jdbc.query("""
                SELECT employee_count, total_gross, total_deductions, total_net, total_employer
                FROM payroll_runs WHERE id = ?
                """, rs -> {
            int employees = rs.getInt("employee_count");
            table.row("Totals", "Gross pay", employees, rs.getBigDecimal("total_gross"));
            table.row("Totals", "Total deductions", employees, rs.getBigDecimal("total_deductions"));
            table.row("Totals", "Net pay", employees, rs.getBigDecimal("total_net"));
            table.row("Totals", "Employer contributions", employees, rs.getBigDecimal("total_employer"));
            table.row("Totals", "Total payroll cost (gross + employer)", employees,
                    rs.getBigDecimal("total_gross").add(rs.getBigDecimal("total_employer")));
        }, runId);
        return table;
    }

    // ------------------------------------------------------------------ contributions

    @Transactional(readOnly = true)
    public ReportTable contributions(YearMonth month, String type) {
        if (!List.of("SSS", "PHILHEALTH", "PAGIBIG").contains(type)) {
            throw new BusinessRuleException("INVALID_FILTER", "Choose SSS, PHILHEALTH or PAGIBIG.");
        }
        String agency = switch (type) {
            case "SSS" -> "SSS";
            case "PHILHEALTH" -> "PhilHealth";
            default -> "Pag-IBIG";
        };
        String idColumn = switch (type) {
            case "SSS" -> "sss_encrypted";
            case "PHILHEALTH" -> "philhealth_encrypted";
            default -> "pagibig_encrypted";
        };
        boolean revealIds = CurrentUser.hasPermission(PermissionCodes.EMPLOYEE_SENSITIVE_READ);
        boolean sss = type.equals("SSS");
        ReportTable table = new ReportTable("contributions-" + type.toLowerCase(Locale.ROOT),
                agency + " Contributions").landscape()
                .subtitle(month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + month.getYear());
        table.column("Employee no.", Kind.TEXT, 11).column("Name", Kind.TEXT, 24)
                .column(agency + " number", Kind.TEXT, 16).columnNoTotal("Monthly basis", Kind.MONEY, 11)
                .column("Employee share", Kind.MONEY, 11).column("Employer share", Kind.MONEY, 11);
        if (sss) {
            table.column("EC", Kind.MONEY, 8);
        }
        table.column("Total", Kind.MONEY, 11);
        // %s is one of three fixed column names chosen above, never user input
        String sql = """
                SELECT e.employee_number, d.employee_name, e.%s AS id_number, max(d.monthly_basis) AS basis,
                       coalesce(sum(l.amount) FILTER (WHERE l.code = ? || '_EE'), 0) AS ee,
                       coalesce(sum(l.amount) FILTER (WHERE l.code = ? || '_ER'), 0) AS er,
                       coalesce(sum(l.amount) FILTER (WHERE l.code = ? || '_EC'), 0) AS ec
                FROM payroll_details d
                JOIN payroll_runs r ON r.id = d.run_id AND r.status = 'FINALIZED'
                JOIN payroll_periods p ON p.id = r.period_id
                JOIN employees e ON e.id = d.employee_id
                JOIN payroll_lines l ON l.detail_id = d.id AND l.code LIKE ? || '\\_%%'
                WHERE p.end_date BETWEEN ? AND ?
                GROUP BY e.employee_number, d.employee_name, e.%s, d.employee_id
                ORDER BY d.employee_name
                """.formatted(idColumn, idColumn);
        int[] revealed = {0};
        jdbc.query(sql, rs -> {
            String encrypted = rs.getString("id_number");
            String idText;
            if (encrypted == null) {
                idText = "MISSING";
            } else if (revealIds) {
                idText = encryptor.decrypt(encrypted);
                revealed[0]++;
            } else {
                idText = "On file";
            }
            BigDecimal ee = rs.getBigDecimal("ee");
            BigDecimal er = rs.getBigDecimal("er");
            BigDecimal ec = rs.getBigDecimal("ec");
            List<Object> row = new ArrayList<>(List.of(rs.getString("employee_number"), rs.getString("employee_name"),
                    idText, rs.getBigDecimal("basis"), ee, er));
            if (sss) {
                row.add(ec);
            }
            row.add(ee.add(er).add(ec));
            table.row(row.toArray());
        }, type, type, type, type, Date.valueOf(month.atDay(1)), Date.valueOf(month.atEndOfMonth()));
        Integer open = jdbc.queryForObject("""
                SELECT count(*) FROM payroll_runs r JOIN payroll_periods p ON p.id = r.period_id
                WHERE p.end_date BETWEEN ? AND ? AND r.status IN ('DRAFT', 'SUBMITTED', 'APPROVED')
                """, Integer.class, Date.valueOf(month.atDay(1)), Date.valueOf(month.atEndOfMonth()));
        if (open != null && open > 0) {
            table.note("WARNING: " + open + " payroll(s) of this month are not finalized and are not included.");
        }
        table.note("From finalized payrolls whose period ends in this month. Check the figures against the "
                + agency + " contribution list or portal before paying.");
        if (!revealIds) {
            table.note("ID numbers are hidden: they need permission to view sensitive employee data.");
        } else if (revealed[0] > 0) {
            audit.record(AuditEvent.of("REPORT_GOVERNMENT_IDS_VIEWED", AuditOutcome.SUCCESS)
                    .entity("REPORT", table.code())
                    .details(Map.of("month", month.toString(), "employees", revealed[0])));
        }
        return table;
    }

    // ------------------------------------------------------------------ expenses

    @Transactional(readOnly = true)
    public ReportTable monthlyExpenses(int year) {
        requireYear(year);
        ReportTable table = new ReportTable("payroll-expenses", "Monthly Payroll Expenses").landscape()
                .subtitle("Year " + year + ", finalized payrolls by the month their period ends");
        table.column("Month", Kind.TEXT, 12).column("Payrolls", Kind.INTEGER, 8).columnNoTotal("Employees", Kind.INTEGER, 9)
                .column("Gross pay", Kind.MONEY, 13).column("Employer contributions", Kind.MONEY, 13)
                .column("Total cost", Kind.MONEY, 13).column("Employee deductions", Kind.MONEY, 13)
                .column("Net pay", Kind.MONEY, 13);
        Map<Integer, Object[]> byMonth = new HashMap<>();
        jdbc.query("""
                SELECT extract(month FROM p.end_date)::int AS month, count(*) AS runs,
                       sum(r.total_gross) AS gross, sum(r.total_employer) AS employer,
                       sum(r.total_deductions) AS deductions, sum(r.total_net) AS net
                FROM payroll_runs r JOIN payroll_periods p ON p.id = r.period_id
                WHERE r.status = 'FINALIZED' AND extract(year FROM p.end_date) = ?
                GROUP BY 1
                """, rs -> {
            byMonth.put(rs.getInt("month"), new Object[] {rs.getInt("runs"), 0,
                    rs.getBigDecimal("gross"), rs.getBigDecimal("employer"), rs.getBigDecimal("deductions"),
                    rs.getBigDecimal("net")});
        }, year);
        jdbc.query("""
                SELECT extract(month FROM p.end_date)::int AS month, count(DISTINCT d.employee_id) AS employees
                FROM payroll_details d
                JOIN payroll_runs r ON r.id = d.run_id AND r.status = 'FINALIZED'
                JOIN payroll_periods p ON p.id = r.period_id
                WHERE extract(year FROM p.end_date) = ?
                GROUP BY 1
                """, rs -> {
            Object[] v = byMonth.get(rs.getInt("month"));
            if (v != null) {
                v[1] = rs.getInt("employees");
            }
        }, year);
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        for (Month month : Month.values()) {
            Object[] v = byMonth.get(month.getValue());
            String name = month.getDisplayName(TextStyle.FULL, Locale.ENGLISH);
            if (v == null) {
                table.row(name, 0, 0, zero, zero, zero, zero, zero);
            } else {
                BigDecimal gross = (BigDecimal) v[2];
                BigDecimal employer = (BigDecimal) v[3];
                table.row(name, v[0], v[1], gross, employer, gross.add(employer), v[4], v[5]);
            }
        }
        table.note("Total cost = gross pay + employer contributions (SSS, EC, PhilHealth, Pag-IBIG).");
        return table;
    }

    // ------------------------------------------------------------------ 13th month

    @Transactional(readOnly = true)
    public ReportTable thirteenthMonth(int year) {
        requireYear(year);
        ReportTable table = new ReportTable("thirteenth-month", "13th Month Pay Computation")
                .subtitle("Year " + year + ", from finalized payrolls whose period ends in " + year);
        table.column("Employee no.", Kind.TEXT, 11).column("Name", Kind.TEXT, 26).column("Department", Kind.TEXT, 16)
                .column("Payrolls", Kind.INTEGER, 8).column("Basic salary earned", Kind.MONEY, 14)
                .column("13th month pay", Kind.MONEY, 13);
        jdbc.query("""
                SELECT e.employee_number, e.last_name || ', ' || e.first_name AS name,
                       (SELECT d2.department_name FROM payroll_details d2 JOIN payroll_runs r2 ON r2.id = d2.run_id
                          JOIN payroll_periods p2 ON p2.id = r2.period_id
                         WHERE d2.employee_id = e.id AND r2.status = 'FINALIZED'
                         ORDER BY p2.end_date DESC LIMIT 1) AS department,
                       count(DISTINCT d.id) AS payrolls,
                       coalesce(sum(l.amount) FILTER (WHERE l.code = ANY (?)), 0) AS basic
                FROM payroll_details d
                JOIN payroll_runs r ON r.id = d.run_id AND r.status = 'FINALIZED'
                JOIN payroll_periods p ON p.id = r.period_id
                JOIN employees e ON e.id = d.employee_id
                LEFT JOIN payroll_lines l ON l.detail_id = d.id AND l.category = 'EARNING'
                WHERE extract(year FROM p.end_date) = ?
                GROUP BY e.id, e.employee_number, e.last_name, e.first_name
                ORDER BY e.last_name, e.first_name
                """, rs -> {
            BigDecimal basic = rs.getBigDecimal("basic").max(BigDecimal.ZERO);
            table.row(rs.getString("employee_number"), rs.getString("name"), rs.getString("department"),
                    rs.getInt("payrolls"), basic, basic.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP));
        }, BASIC_SALARY_CODES.toArray(new String[0]), year);
        table.note("13th month pay = basic salary earned in the year / 12 (Presidential Decree 851). Basic salary "
                + "here is basic pay and paid leave, less absences, late, undertime and leave without pay. It leaves "
                + "out overtime, premiums, night differential, holiday pay, allowances and one-time items.");
        table.note("This is a computation only: pay it as a one-time item in a payroll. Have the accountant confirm "
                + "the basis, and the tax-exempt ceiling for 13th month pay and other benefits.");
        return table;
    }

    private static void requireYear(int year) {
        if (year < 2000 || year > 2100) {
            throw new BusinessRuleException("INVALID_FILTER", "Choose a year between 2000 and 2100.");
        }
    }
}
