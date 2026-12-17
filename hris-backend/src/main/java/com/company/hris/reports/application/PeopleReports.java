package com.company.hris.reports.application;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.reports.domain.ReportTable;
import com.company.hris.reports.domain.ReportTable.Kind;
import com.company.hris.security.application.CurrentUser;

/**
 * Employee masterlist, leave and audit log reports. Reports read the tables directly with read-only
 * SQL; they never change data.
 */
@Service
public class PeopleReports {

    private static final List<String> STATUSES = List.of("ACTIVE", "SUSPENDED", "RESIGNED", "TERMINATED",
            "END_OF_CONTRACT", "RETIRED", "DECEASED", "INACTIVE");

    private final JdbcTemplate jdbc;

    public PeopleReports(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param status an employment status, "CURRENT" (active and suspended) or null for everyone
     */
    @Transactional(readOnly = true)
    public ReportTable masterlist(String status, UUID departmentId, LocalDate asOf) {
        if (status != null && !status.equals("CURRENT") && !STATUSES.contains(status)) {
            throw new BusinessRuleException("INVALID_FILTER", "Unknown employment status: " + status);
        }
        boolean withRates = CurrentUser.hasPermission(PermissionCodes.COMPENSATION_READ);
        ReportTable table = new ReportTable("employees", "Employee Masterlist").landscape()
                .subtitle(status == null ? "All employees" : status.equals("CURRENT") ? "Active and suspended employees"
                        : "Employment status: " + label(status));
        table.column("Employee no.", Kind.TEXT, 11).column("Name", Kind.TEXT, 26).column("Department", Kind.TEXT, 18)
                .column("Position", Kind.TEXT, 18).column("Type", Kind.TEXT, 12).column("Status", Kind.TEXT, 11)
                .column("Hired", Kind.DATE, 12).column("Regularized", Kind.DATE, 12).column("Separated", Kind.DATE, 12);
        if (withRates) {
            table.columnNoTotal("Rate", Kind.MONEY, 12).column("Rate type", Kind.TEXT, 9);
        }
        table.column("Supervisor", Kind.TEXT, 20);
        jdbc.query("""
                SELECT e.employee_number, e.last_name || ', ' || e.first_name
                           || coalesce(' ' || left(e.middle_name, 1) || '.', '') AS name,
                       d.name AS department, p.title AS position, ed.employment_type, ed.employment_status,
                       ed.hire_date, ed.regularization_date, ed.separation_date,
                       s.last_name || ', ' || s.first_name AS supervisor,
                       r.amount, r.rate_type
                FROM employees e
                JOIN employment_details ed ON ed.employee_id = e.id
                JOIN departments d ON d.id = ed.department_id
                JOIN positions p ON p.id = ed.position_id
                LEFT JOIN employees s ON s.id = ed.supervisor_id
                LEFT JOIN compensation_rates r ON r.employee_id = e.id AND r.effective_from <= ?
                     AND (r.effective_to IS NULL OR r.effective_to >= ?)
                WHERE (?::text IS NULL OR ed.employment_status = ?::text
                       OR (?::text = 'CURRENT' AND ed.employment_status IN ('ACTIVE', 'SUSPENDED')))
                  AND (?::uuid IS NULL OR ed.department_id = ?::uuid)
                ORDER BY d.name, e.last_name, e.first_name
                """, rs -> {
            List<Object> row = new ArrayList<>(List.of(rs.getString("employee_number"), rs.getString("name"),
                    rs.getString("department"), rs.getString("position"), label(rs.getString("employment_type")),
                    label(rs.getString("employment_status"))));
            row.add(date(rs.getDate("hire_date")));
            row.add(date(rs.getDate("regularization_date")));
            row.add(date(rs.getDate("separation_date")));
            if (withRates) {
                row.add(rs.getBigDecimal("amount"));
                row.add(rs.getString("rate_type") == null ? null : label(rs.getString("rate_type")));
            }
            row.add(rs.getString("supervisor"));
            table.row(row.toArray());
        }, Date.valueOf(asOf), Date.valueOf(asOf), status, status, status, departmentId, departmentId);
        table.note(table.rows().size() + " employee(s). Government ID numbers are not included.");
        if (withRates) {
            table.note("Rates are those in effect on " + ReportFormat.date(asOf) + ".");
        }
        return table;
    }

    @Transactional(readOnly = true)
    public ReportTable leave(LocalDate from, LocalDate to, String status) {
        ReportRanges.require(from, to, 366);
        if (status != null && !List.of("PENDING", "APPROVED", "REJECTED", "CANCELLED").contains(status)) {
            throw new BusinessRuleException("INVALID_FILTER", "Unknown leave status: " + status);
        }
        ReportTable table = new ReportTable("leave", "Leave Report").landscape()
                .subtitle("Leave overlapping " + ReportFormat.date(from) + " to " + ReportFormat.date(to)
                        + (status == null ? "" : ", status " + label(status)));
        table.column("Employee no.", Kind.TEXT, 11).column("Name", Kind.TEXT, 24).column("Leave type", Kind.TEXT, 18)
                .column("Paid", Kind.TEXT, 6).column("From", Kind.DATE, 12).column("To", Kind.DATE, 12)
                .column("Days", Kind.NUMBER, 7).column("Status", Kind.TEXT, 10).column("Filed", Kind.DATETIME, 17)
                .column("Decided by", Kind.TEXT, 14);
        jdbc.query("""
                SELECT e.employee_number, e.last_name || ', ' || e.first_name AS name, t.name AS type, t.paid,
                       l.start_date, l.end_date, l.days, l.status, l.filed_at, u.username AS decided_by
                FROM leave_requests l
                JOIN employees e ON e.id = l.employee_id
                JOIN leave_types t ON t.id = l.leave_type_id
                LEFT JOIN users u ON u.id = l.decided_by
                WHERE l.start_date <= ? AND l.end_date >= ? AND (?::text IS NULL OR l.status = ?::text)
                ORDER BY l.start_date, e.last_name, e.first_name
                """, rs -> {
            table.row(rs.getString("employee_number"), rs.getString("name"), rs.getString("type"),
                    rs.getBoolean("paid") ? "Yes" : "No", date(rs.getDate("start_date")), date(rs.getDate("end_date")),
                    rs.getBigDecimal("days"), label(rs.getString("status")), instant(rs.getTimestamp("filed_at")),
                    rs.getString("decided_by"));
        }, Date.valueOf(to), Date.valueOf(from), status, status);
        table.note("Days are the whole leave, including days outside the chosen dates. Reasons are not shown "
                + "because they may hold health information.");
        return table;
    }

    @Transactional(readOnly = true)
    public ReportTable audit(LocalDate from, LocalDate to, String action, String actor) {
        ReportRanges.require(from, to, 366);
        ReportTable table = new ReportTable("audit", "Audit Log").landscape()
                .subtitle(ReportFormat.date(from) + " to " + ReportFormat.date(to)
                        + (action == null ? "" : ", action " + action) + (actor == null ? "" : ", user " + actor));
        table.column("When", Kind.DATETIME, 17).column("User", Kind.TEXT, 14).column("Action", Kind.TEXT, 24)
                .column("Outcome", Kind.TEXT, 9).column("Record", Kind.TEXT, 16).column("IP address", Kind.TEXT, 13)
                .column("Details", Kind.TEXT, 44);
        int limit = 10_000;
        jdbc.query("""
                SELECT occurred_at, actor_username, action, outcome, entity_type, entity_id, ip_address,
                       details::text AS details
                FROM audit_logs
                WHERE occurred_at >= (?::date)::timestamp AT TIME ZONE 'Asia/Manila'
                  AND occurred_at < ((?::date) + 1)::timestamp AT TIME ZONE 'Asia/Manila'
                  AND (?::text IS NULL OR action ILIKE '%' || ?::text || '%')
                  AND (?::text IS NULL OR actor_username = ?::text)
                ORDER BY occurred_at DESC
                LIMIT ?
                """, rs -> {
            String details = rs.getString("details");
            if (details != null && details.length() > 300) {
                details = details.substring(0, 297) + "...";
            }
            String entity = rs.getString("entity_type") == null ? null
                    : rs.getString("entity_type") + (rs.getString("entity_id") == null ? "" : " " + rs.getString("entity_id"));
            table.row(instant(rs.getTimestamp("occurred_at")), rs.getString("actor_username"), rs.getString("action"),
                    label(rs.getString("outcome")), entity, rs.getString("ip_address"), details);
        }, Date.valueOf(from), Date.valueOf(to), action, action, actor, actor, limit);
        if (table.rows().size() == limit) {
            table.note("Only the newest " + limit + " entries are shown. Narrow the dates to see the rest.");
        }
        return table;
    }

    static LocalDate date(Date date) {
        return date == null ? null : date.toLocalDate();
    }

    static java.time.Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    /** ACTIVE -> Active, END_OF_CONTRACT -> End of contract. */
    static String label(String code) {
        if (code == null) {
            return null;
        }
        String text = code.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
