package com.company.hris.leave.infrastructure;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.company.hris.leave.domain.LeaveDayCounter.LeaveDate;

/** The insert-only rows of leave_request_days. */
@Repository
public class LeaveDayStore {

    /** An approved leave day for the time record. */
    public record ApprovedDay(LocalDate date, String typeCode, BigDecimal days, boolean paid) {
    }

    private final JdbcTemplate jdbc;

    public LeaveDayStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID requestId, List<LeaveDate> dates) {
        jdbc.batchUpdate("insert into leave_request_days (leave_request_id, leave_date, days) values (?, ?, ?)",
                dates, 500, (ps, d) -> {
                    ps.setObject(1, requestId);
                    ps.setDate(2, Date.valueOf(d.date()));
                    ps.setBigDecimal(3, d.days());
                });
    }

    public Map<UUID, List<LocalDate>> datesFor(Collection<UUID> requestIds) {
        Map<UUID, List<LocalDate>> result = new HashMap<>();
        if (requestIds.isEmpty()) {
            return result;
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(requestIds.size(), "?"));
        jdbc.query("select leave_request_id, leave_date from leave_request_days where leave_request_id in ("
                        + placeholders + ") order by leave_date",
                rs -> {
                    result.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
                            .add(rs.getObject(2, LocalDate.class));
                },
                requestIds.toArray());
        return result;
    }

    public List<ApprovedDay> approvedDays(UUID employeeId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                        select d.leave_date, t.code, d.days, t.paid
                        from leave_request_days d
                        join leave_requests r on r.id = d.leave_request_id
                        join leave_types t on t.id = r.leave_type_id
                        where r.employee_id = ? and r.status = 'APPROVED' and d.leave_date between ? and ?
                        """,
                (rs, row) -> new ApprovedDay(rs.getObject(1, LocalDate.class), rs.getString(2),
                        rs.getBigDecimal(3), rs.getBoolean(4)),
                employeeId, Date.valueOf(from), Date.valueOf(to));
    }

    /** Serialises balance changes of one employee, type and year until the transaction ends. */
    public void lockBalance(UUID employeeId, UUID typeId, int year) {
        String key = "leave-balance:" + employeeId + ":" + typeId + ":" + year;
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?::text, 0))", rs -> {
        }, key);
    }
}
