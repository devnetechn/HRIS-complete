package com.company.hris.payroll.infrastructure;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.company.hris.contracts.employee.RateType;
import com.company.hris.contracts.payroll.ContributionPortion;
import com.company.hris.contracts.payroll.PayFrequency;
import com.company.hris.contracts.payroll.PayItemKind;
import com.company.hris.contracts.payroll.PayLineCategory;
import com.company.hris.contracts.payroll.PayrollAction;
import com.company.hris.contracts.payroll.PayrollStatus;
import com.company.hris.payroll.domain.PayLine;

/** Payroll periods, computed details and lines, one-time items and the approval trail. */
@Repository
public class PayrollStore {

    public record Period(UUID id, PayFrequency frequency, LocalDate startDate, LocalDate endDate, LocalDate payDate,
                         ContributionPortion portion, boolean active) {
    }

    public record Detail(UUID id, UUID runId, UUID employeeId, String employeeNumber, String employeeName,
                         String departmentName, String positionTitle, RateType rateType, BigDecimal rateAmount,
                         BigDecimal dailyRate, BigDecimal monthlyBasis, BigDecimal daysWorked, BigDecimal daysAbsent,
                         int lateUndertimeMinutes, int overtimeMinutes, BigDecimal paidLeaveDays,
                         BigDecimal unpaidLeaveDays, BigDecimal grossPay, BigDecimal taxableIncome,
                         BigDecimal employeeContributions, BigDecimal employerContributions,
                         BigDecimal withholdingTax, BigDecimal otherDeductions, BigDecimal netPay, String warnings) {
    }

    public record RunItem(UUID id, UUID runId, UUID employeeId, PayItemKind kind, String label, BigDecimal amount,
                          boolean taxable, String reason, UUID createdBy, Instant createdAt) {
    }

    public record Approval(PayrollAction action, String note, UUID actor, Instant actedAt) {
    }

    private static final String DETAIL_COLUMNS = """
            id, run_id, employee_id, employee_number, employee_name, department_name, position_title, rate_type,
            rate_amount, daily_rate, monthly_basis, days_worked, days_absent, late_undertime_minutes,
            overtime_minutes, paid_leave_days, unpaid_leave_days, gross_pay, taxable_income,
            employee_contributions, employer_contributions, withholding_tax, other_deductions, net_pay, warnings
            """;

    private static final RowMapper<Detail> DETAIL = (rs, n) -> new Detail(rs.getObject(1, UUID.class),
            rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5),
            rs.getString(6), rs.getString(7), RateType.valueOf(rs.getString(8)), rs.getBigDecimal(9),
            rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBigDecimal(12), rs.getBigDecimal(13), rs.getInt(14),
            rs.getInt(15), rs.getBigDecimal(16), rs.getBigDecimal(17), rs.getBigDecimal(18), rs.getBigDecimal(19),
            rs.getBigDecimal(20), rs.getBigDecimal(21), rs.getBigDecimal(22), rs.getBigDecimal(23),
            rs.getBigDecimal(24), rs.getString(25));

    private final JdbcTemplate jdbc;

    public PayrollStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ periods

    public UUID insertPeriod(PayFrequency frequency, LocalDate start, LocalDate end, LocalDate payDate,
                             ContributionPortion portion, UUID by) {
        return jdbc.queryForObject("""
                insert into payroll_periods (pay_frequency, start_date, end_date, pay_date, contribution_portion,
                    created_by) values (?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, frequency.name(), Date.valueOf(start), Date.valueOf(end), Date.valueOf(payDate),
                portion.name(), by);
    }

    public Optional<Period> period(UUID id) {
        return jdbc.query("select id, pay_frequency, start_date, end_date, pay_date, contribution_portion, active "
                + "from payroll_periods where id = ?", PayrollStore::period, id).stream().findFirst();
    }

    public Map<UUID, Period> periods(Collection<UUID> ids) {
        Map<UUID, Period> result = new HashMap<>();
        if (ids.isEmpty()) {
            return result;
        }
        jdbc.query("select id, pay_frequency, start_date, end_date, pay_date, contribution_portion, active "
                        + "from payroll_periods where id in (" + placeholders(ids.size()) + ")",
                rs -> {
                    Period p = period(rs, 0);
                    result.put(p.id(), p);
                }, ids.toArray());
        return result;
    }

    /** An active period sharing a date with the range, if any. */
    public Optional<Period> overlappingPeriod(LocalDate start, LocalDate end) {
        return jdbc.query("select id, pay_frequency, start_date, end_date, pay_date, contribution_portion, active "
                        + "from payroll_periods where active and start_date <= ? and end_date >= ? limit 1",
                PayrollStore::period, Date.valueOf(end), Date.valueOf(start)).stream().findFirst();
    }

    public void deactivatePeriod(UUID id) {
        jdbc.update("update payroll_periods set active = false where id = ?", id);
    }

    /** Runs not yet finalized or cancelled whose period starts before {@code start}. */
    public List<LocalDate> openRunsBefore(LocalDate start) {
        return jdbc.queryForList("""
                select p.start_date from payroll_runs r join payroll_periods p on p.id = r.period_id
                where r.status in ('DRAFT', 'SUBMITTED', 'APPROVED') and p.start_date < ? order by p.start_date
                """, LocalDate.class, Date.valueOf(start));
    }

    /** Run ids, newest period first, optionally of one status, with periods starting in the range. */
    public List<UUID> runIds(PayrollStatus status, LocalDate from, LocalDate to) {
        return jdbc.queryForList("""
                select r.id from payroll_runs r join payroll_periods p on p.id = r.period_id
                where p.start_date between ? and ? and (? = '' or r.status = ?)
                order by p.start_date desc, r.created_at desc limit 500
                """, UUID.class, Date.valueOf(from), Date.valueOf(to), status == null ? "" : status.name(),
                status == null ? "" : status.name());
    }

    /** Serializes changes under one key (a run id, or a name) within the transaction. */
    public void lock(String key) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?::text, 0))", rs -> {
        }, "payroll:" + key);
    }

    /** Loans whose finalized deductions plus this run's would exceed the loan. */
    public List<UUID> overpaidLoans(UUID runId) {
        return jdbc.queryForList("""
                select l.loan_id
                from payroll_lines l join payroll_details d on d.id = l.detail_id
                    join employee_loans e on e.id = l.loan_id
                where d.run_id = ?
                  and l.amount + coalesce((select sum(x.amount) from payroll_lines x
                                             join payroll_details xd on xd.id = x.detail_id
                                             join payroll_runs xr on xr.id = xd.run_id
                                           where x.loan_id = l.loan_id and xr.status = 'FINALIZED'), 0) > e.principal
                """, UUID.class, runId);
    }

    // ------------------------------------------------------------------ details and lines

    public void deleteDetails(UUID runId, UUID employeeId) {
        if (employeeId == null) {
            jdbc.update("delete from payroll_details where run_id = ?", runId);
        } else {
            jdbc.update("delete from payroll_details where run_id = ? and employee_id = ?", runId, employeeId);
        }
    }

    public void insertDetail(Detail d, List<PayLine> lines) {
        jdbc.update("insert into payroll_details (" + DETAIL_COLUMNS + ") values (" + placeholders(25) + ")",
                d.id(), d.runId(), d.employeeId(), d.employeeNumber(), d.employeeName(), d.departmentName(),
                d.positionTitle(), d.rateType().name(), d.rateAmount(), d.dailyRate(), d.monthlyBasis(),
                d.daysWorked(), d.daysAbsent(), d.lateUndertimeMinutes(), d.overtimeMinutes(), d.paidLeaveDays(),
                d.unpaidLeaveDays(), d.grossPay(), d.taxableIncome(), d.employeeContributions(),
                d.employerContributions(), d.withholdingTax(), d.otherDeductions(), d.netPay(), d.warnings());
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            PayLine l = lines.get(i);
            rows.add(new Object[]{d.id(), i + 1, l.category().name(), l.code(), l.label(), l.quantity(), l.unit(),
                    l.amount(), l.taxable(), l.loanId()});
        }
        jdbc.batchUpdate("""
                insert into payroll_lines (detail_id, line_no, category, code, label, quantity, unit, amount, taxable,
                    loan_id) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, rows);
    }

    public List<Detail> details(UUID runId) {
        return jdbc.query("select " + DETAIL_COLUMNS + " from payroll_details where run_id = ? "
                + "order by employee_number", DETAIL, runId);
    }

    public Optional<Detail> detail(UUID id) {
        return jdbc.query("select " + DETAIL_COLUMNS + " from payroll_details where id = ?", DETAIL, id)
                .stream().findFirst();
    }

    public Map<UUID, List<PayLine>> lines(Collection<UUID> detailIds) {
        Map<UUID, List<PayLine>> result = new HashMap<>();
        if (detailIds.isEmpty()) {
            return result;
        }
        jdbc.query("select detail_id, category, code, label, quantity, unit, amount, taxable, loan_id "
                        + "from payroll_lines where detail_id in (" + placeholders(detailIds.size()) + ") "
                        + "order by detail_id, line_no",
                rs -> {
                    result.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new PayLine(
                            PayLineCategory.valueOf(rs.getString(2)), rs.getString(3), rs.getString(4),
                            rs.getBigDecimal(5), rs.getString(6), rs.getBigDecimal(7), rs.getBoolean(8),
                            rs.getObject(9, UUID.class)));
                }, detailIds.toArray());
        return result;
    }

    /** Run totals from the details: count, gross, deductions, net, employer share. */
    public Object[] totals(UUID runId) {
        return jdbc.queryForObject("""
                select count(*), coalesce(sum(gross_pay), 0),
                       coalesce(sum(employee_contributions + withholding_tax + other_deductions), 0),
                       coalesce(sum(net_pay), 0), coalesce(sum(employer_contributions), 0),
                       count(*) filter (where warnings is not null)
                from payroll_details where run_id = ?
                """, (rs, n) -> new Object[]{rs.getInt(1), rs.getBigDecimal(2), rs.getBigDecimal(3),
                rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getInt(6)}, runId);
    }

    public Map<UUID, Integer> employeesWithWarnings(Collection<UUID> runIds) {
        Map<UUID, Integer> result = new HashMap<>();
        if (runIds.isEmpty()) {
            return result;
        }
        jdbc.query("select run_id, count(*) from payroll_details where warnings is not null and run_id in ("
                        + placeholders(runIds.size()) + ") group by run_id",
                rs -> {
                    result.put(rs.getObject(1, UUID.class), rs.getInt(2));
                }, runIds.toArray());
        return result;
    }

    public boolean hasNegativeNet(UUID runId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from payroll_details where run_id = ? and net_pay < 0)", Boolean.class,
                runId));
    }

    /**
     * Contribution line amounts (by code) that finalized payrolls already deducted for an employee in the
     * contribution month, the month of the period's last day.
     */
    public Map<String, BigDecimal> contributionsInMonth(UUID employeeId, YearMonth month) {
        Map<String, BigDecimal> result = new HashMap<>();
        jdbc.query("""
                select l.code, sum(l.amount)
                from payroll_lines l
                    join payroll_details d on d.id = l.detail_id
                    join payroll_runs r on r.id = d.run_id
                    join payroll_periods p on p.id = r.period_id
                where d.employee_id = ? and r.status = 'FINALIZED' and l.category in ('CONTRIBUTION', 'EMPLOYER')
                  and p.end_date between ? and ?
                group by l.code
                """, rs -> {
            result.put(rs.getString(1), rs.getBigDecimal(2));
        }, employeeId, Date.valueOf(month.atDay(1)), Date.valueOf(month.atEndOfMonth()));
        return result;
    }

    /** What finalized payrolls deducted for each loan. */
    public Map<UUID, BigDecimal> loanPayments(Collection<UUID> loanIds) {
        Map<UUID, BigDecimal> result = new HashMap<>();
        if (loanIds.isEmpty()) {
            return result;
        }
        jdbc.query("""
                select l.loan_id, sum(l.amount)
                from payroll_lines l
                    join payroll_details d on d.id = l.detail_id
                    join payroll_runs r on r.id = d.run_id
                where r.status = 'FINALIZED' and l.loan_id in (%s)
                group by l.loan_id
                """.formatted(placeholders(loanIds.size())), rs -> {
            result.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2));
        }, loanIds.toArray());
        return result;
    }

    // ------------------------------------------------------------------ one-time items

    public UUID insertRunItem(UUID runId, UUID employeeId, PayItemKind kind, String label, BigDecimal amount,
                              boolean taxable, String reason, UUID by) {
        return jdbc.queryForObject("""
                insert into payroll_run_items (run_id, employee_id, kind, label, amount, taxable, reason, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, runId, employeeId, kind.name(), label, amount, taxable, reason, by);
    }

    public List<RunItem> runItems(UUID runId) {
        return jdbc.query("select id, run_id, employee_id, kind, label, amount, taxable, reason, created_by, "
                + "created_at from payroll_run_items where run_id = ? order by created_at", PayrollStore::runItem, runId);
    }

    public Optional<RunItem> runItem(UUID id) {
        return jdbc.query("select id, run_id, employee_id, kind, label, amount, taxable, reason, created_by, "
                + "created_at from payroll_run_items where id = ?", PayrollStore::runItem, id).stream().findFirst();
    }

    public void deleteRunItem(UUID id) {
        jdbc.update("delete from payroll_run_items where id = ?", id);
    }

    // ------------------------------------------------------------------ approval trail

    public void recordAction(UUID runId, PayrollAction action, String note, UUID actor) {
        jdbc.update("insert into payroll_approvals (run_id, action, note, actor, acted_at) values (?, ?, ?, ?, clock_timestamp())", runId,
                action.name(), note, actor);
    }

    public List<Approval> approvals(UUID runId) {
        return jdbc.query("select action, note, actor, acted_at from payroll_approvals where run_id = ? "
                        + "order by acted_at, id",
                (rs, n) -> new Approval(PayrollAction.valueOf(rs.getString(1)), rs.getString(2),
                        rs.getObject(3, UUID.class), rs.getTimestamp(4).toInstant()), runId);
    }

    private static Period period(ResultSet rs, int n) throws SQLException {
        return new Period(rs.getObject(1, UUID.class), PayFrequency.valueOf(rs.getString(2)),
                rs.getObject(3, LocalDate.class), rs.getObject(4, LocalDate.class), rs.getObject(5, LocalDate.class),
                ContributionPortion.valueOf(rs.getString(6)), rs.getBoolean(7));
    }

    private static RunItem runItem(ResultSet rs, int n) throws SQLException {
        return new RunItem(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                PayItemKind.valueOf(rs.getString(4)), rs.getString(5), rs.getBigDecimal(6), rs.getBoolean(7),
                rs.getString(8), rs.getObject(9, UUID.class), rs.getTimestamp(10).toInstant());
    }

    private static String placeholders(int n) {
        return String.join(",", Collections.nCopies(n, "?"));
    }
}
