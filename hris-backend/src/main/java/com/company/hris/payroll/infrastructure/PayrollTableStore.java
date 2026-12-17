package com.company.hris.payroll.infrastructure;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.company.hris.contracts.payroll.ContributionBracket;
import com.company.hris.contracts.payroll.ContributionType;
import com.company.hris.contracts.payroll.PayFrequency;
import com.company.hris.contracts.payroll.TaxBracket;

/**
 * Contribution and tax tables. Both kinds share one shape: a header keyed by a kind (contribution type
 * or pay frequency) and an effective period, with numbered brackets.
 */
@Repository
public class PayrollTableStore {

    public record Header(UUID id, String kind, LocalDate effectiveFrom, LocalDate effectiveTo, String source,
                         UUID createdBy, Instant createdAt) {
    }

    private final JdbcTemplate jdbc;

    public PayrollTableStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ headers

    public List<Header> contributionTables() {
        return headers("select id, contribution_type, effective_from, effective_to, source, created_by, created_at "
                + "from contribution_tables order by contribution_type, effective_from desc");
    }

    public List<Header> taxTables() {
        return headers("select id, pay_frequency, effective_from, effective_to, source, created_by, created_at "
                + "from tax_tables order by pay_frequency, effective_from desc");
    }

    public Optional<Header> contributionTable(UUID id) {
        return headers("select id, contribution_type, effective_from, effective_to, source, created_by, created_at "
                + "from contribution_tables where id = ?", id).stream().findFirst();
    }

    public Optional<Header> taxTable(UUID id) {
        return headers("select id, pay_frequency, effective_from, effective_to, source, created_by, created_at "
                + "from tax_tables where id = ?", id).stream().findFirst();
    }

    public Optional<Header> effectiveContribution(ContributionType type, LocalDate date) {
        return headers("select id, contribution_type, effective_from, effective_to, source, created_by, created_at "
                        + "from contribution_tables where contribution_type = ? and effective_from <= ? "
                        + "and (effective_to is null or effective_to >= ?)",
                type.name(), Date.valueOf(date), Date.valueOf(date)).stream().findFirst();
    }

    public Optional<Header> effectiveTax(PayFrequency frequency, LocalDate date) {
        return headers("select id, pay_frequency, effective_from, effective_to, source, created_by, created_at "
                        + "from tax_tables where pay_frequency = ? and effective_from <= ? "
                        + "and (effective_to is null or effective_to >= ?)",
                frequency.name(), Date.valueOf(date), Date.valueOf(date)).stream().findFirst();
    }

    /** Serializes table changes of one kind, so closing the previous table and adding the next cannot race. */
    public void lockKind(String table, String kind) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?::text, 0))", rs -> {
        }, table + ":" + kind);
    }

    /** The latest table of a kind, if any. */
    public Optional<Header> latest(String table, String kindColumn, String kind) {
        return headers("select id, " + kindColumn + ", effective_from, effective_to, source, created_by, created_at "
                + "from " + table + " where " + kindColumn + " = ? order by effective_from desc limit 1", kind)
                .stream().findFirst();
    }

    public void setEffectiveTo(String table, UUID id, LocalDate effectiveTo) {
        jdbc.update("update " + table + " set effective_to = ? where id = ?",
                effectiveTo == null ? null : Date.valueOf(effectiveTo), id);
    }

    /** True when a payroll that is not cancelled covers a date the table applies to. */
    public boolean usedByPayroll(LocalDate from, LocalDate to) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from payroll_periods p join payroll_runs r on r.period_id = p.id
                               where r.status <> 'CANCELLED' and r.computed_at is not null
                                 and p.end_date >= ? and (?::date is null or p.start_date <= ?::date))
                """, Boolean.class, Date.valueOf(from), to == null ? null : Date.valueOf(to),
                to == null ? null : Date.valueOf(to)));
    }

    public void delete(String table, UUID id) {
        jdbc.update("delete from " + table + " where id = ?", id);
    }

    // ------------------------------------------------------------------ contribution tables

    public UUID insertContribution(ContributionType type, LocalDate from, String source, UUID by,
                                   List<ContributionBracket> brackets) {
        UUID id = jdbc.queryForObject("insert into contribution_tables (contribution_type, effective_from, source, "
                        + "created_by) values (?, ?, ?, ?) returning id", UUID.class, type.name(), Date.valueOf(from),
                source, by);
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < brackets.size(); i++) {
            ContributionBracket b = brackets.get(i);
            rows.add(new Object[]{id, i + 1, b.lowerBound(), b.upperBound(), b.employeeFixed(), b.employerFixed(),
                    b.ecFixed(), b.employeeRate(), b.employerRate(), b.baseFloor(), b.baseCeiling()});
        }
        jdbc.batchUpdate("""
                insert into contribution_brackets (table_id, line_no, lower_bound, upper_bound, employee_fixed,
                    employer_fixed, ec_fixed, employee_rate, employer_rate, base_floor, base_ceiling)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, rows);
        return id;
    }

    public List<ContributionBracket> contributionBrackets(UUID tableId) {
        return jdbc.query("""
                select lower_bound, upper_bound, employee_fixed, employer_fixed, ec_fixed, employee_rate,
                       employer_rate, base_floor, base_ceiling
                from contribution_brackets where table_id = ? order by line_no
                """, (rs, n) -> new ContributionBracket(rs.getBigDecimal(1), rs.getBigDecimal(2),
                rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6),
                rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9)), tableId);
    }

    // ------------------------------------------------------------------ tax tables

    public UUID insertTax(PayFrequency frequency, LocalDate from, String source, UUID by, List<TaxBracket> brackets) {
        UUID id = jdbc.queryForObject("insert into tax_tables (pay_frequency, effective_from, source, created_by) "
                + "values (?, ?, ?, ?) returning id", UUID.class, frequency.name(), Date.valueOf(from), source, by);
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < brackets.size(); i++) {
            TaxBracket b = brackets.get(i);
            rows.add(new Object[]{id, i + 1, b.lowerBound(), b.upperBound(), b.baseTax(), b.rate(), b.excessOver()});
        }
        jdbc.batchUpdate("""
                insert into tax_brackets (table_id, line_no, lower_bound, upper_bound, base_tax, rate, excess_over)
                values (?, ?, ?, ?, ?, ?, ?)
                """, rows);
        return id;
    }

    public List<TaxBracket> taxBrackets(UUID tableId) {
        return jdbc.query("""
                select lower_bound, upper_bound, base_tax, rate, excess_over
                from tax_brackets where table_id = ? order by line_no
                """, (rs, n) -> new TaxBracket(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3),
                rs.getBigDecimal(4), rs.getBigDecimal(5)), tableId);
    }

    private List<Header> headers(String sql, Object... args) {
        return jdbc.query(sql, (rs, n) -> new Header(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getObject(3, LocalDate.class), rs.getObject(4, LocalDate.class), rs.getString(5),
                rs.getObject(6, UUID.class), rs.getTimestamp(7).toInstant()), args);
    }
}
