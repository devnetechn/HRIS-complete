package com.company.hris.reports.application;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.reports.domain.ReportTable;
import com.company.hris.reports.domain.ReportTable.Kind;

/**
 * Every manual change to time: punches added or voided and overtime approved or revoked, with who made it
 * and why. Read from the audit log, which keeps these events append-only.
 */
@Service
public class TimeChangeReports {

    static final int MAX_DAYS = 93;
    private static final Map<String, String> CHANGES = Map.of(
            "PUNCH_ADDED_MANUALLY", "Punch added",
            "PUNCH_VOIDED", "Punch voided",
            "OVERTIME_APPROVED", "Overtime approved",
            "OVERTIME_APPROVAL_REVOKED", "Overtime revoked");

    private final JdbcTemplate jdbc;

    public TimeChangeReports(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Changes made from {@code from} to {@code to}, Manila dates, oldest first. */
    @Transactional(readOnly = true)
    public ReportTable timeChanges(LocalDate from, LocalDate to) {
        ReportRanges.require(from, to, MAX_DAYS);
        ReportTable table = new ReportTable("time-changes", "Time Changes").landscape()
                .subtitle("Changes made " + ReportFormat.date(from) + " to " + ReportFormat.date(to));
        table.column("Changed at", Kind.DATETIME, 16).column("By", Kind.TEXT, 14).column("Employee no.", Kind.TEXT, 11)
                .column("Employee", Kind.TEXT, 22).column("Change", Kind.TEXT, 16).column("Affects", Kind.TEXT, 22)
                .column("Reason", Kind.TEXT, 36);
        jdbc.query("""
                SELECT a.occurred_at, a.actor_username, a.action, e.employee_number,
                       e.last_name || ', ' || e.first_name AS name,
                       a.details ->> 'punchTime' AS punch_time, a.details ->> 'type' AS punch_type,
                       a.details ->> 'workDate' AS work_date, a.details ->> 'minutes' AS minutes,
                       a.details ->> 'reason' AS reason
                FROM audit_logs a
                         LEFT JOIN employees e ON e.id::text = a.entity_id
                WHERE a.action IN ('PUNCH_ADDED_MANUALLY', 'PUNCH_VOIDED', 'OVERTIME_APPROVED', 'OVERTIME_APPROVAL_REVOKED')
                  AND a.outcome = 'SUCCESS'
                  AND a.entity_type = 'EMPLOYEE'
                  AND a.occurred_at >= (?::date)::timestamp AT TIME ZONE 'Asia/Manila'
                  AND a.occurred_at < ((?::date) + 1)::timestamp AT TIME ZONE 'Asia/Manila'
                ORDER BY a.occurred_at, a.id
                """, rs -> {
            String action = rs.getString("action");
            table.row(PeopleReports.instant(rs.getTimestamp("occurred_at")), rs.getString("actor_username"),
                    rs.getString("employee_number"), rs.getString("name"), CHANGES.get(action),
                    affects(action, rs.getString("punch_time"), rs.getString("punch_type"), rs.getString("work_date"),
                            rs.getString("minutes")),
                    rs.getString("reason"));
        }, Date.valueOf(from), Date.valueOf(to));
        table.note("Punches are never deleted: a wrong punch is voided and stays on record.");
        return table;
    }

    /** The punch or the overtime day a change touched. */
    static String affects(String action, String punchTime, String punchType, String workDate, String minutes) {
        if (action.startsWith("PUNCH")) {
            if (punchTime == null) {
                return "";
            }
            // a manual punch records the local time typed in; a void records the stored instant
            Instant instant = punchTime.endsWith("Z")
                    ? Instant.parse(punchTime)
                    : LocalDateTime.parse(punchTime).atZone(ReportFormat.MANILA).toInstant();
            return ReportFormat.dateTime(instant) + (punchType == null ? "" : ", " + punchType);
        }
        String day = workDate == null ? "" : ReportFormat.date(LocalDate.parse(workDate));
        return minutes == null ? day : day + ", " + ReportFormat.minutes(Long.parseLong(minutes));
    }
}
