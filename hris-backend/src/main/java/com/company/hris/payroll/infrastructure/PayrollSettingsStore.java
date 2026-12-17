package com.company.hris.payroll.infrastructure;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.company.hris.contracts.payroll.PayrollSettingsRequest;

/** The single payroll_settings row. */
@Repository
public class PayrollSettingsStore {

    public record Row(Integer workDaysPerYear, BigDecimal hoursPerDay, BigDecimal restDayRate,
                      BigDecimal specialHolidayRate, BigDecimal specialHolidayRestRate,
                      BigDecimal regularHolidayRate, BigDecimal regularHolidayRestRate, BigDecimal overtimeRate,
                      BigDecimal overtimePremiumRate, BigDecimal nightDifferentialRate,
                      boolean requireSeparateApprover, UUID updatedBy, Instant updatedAt, long version) {
    }

    private final JdbcTemplate jdbc;

    public PayrollSettingsStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Row get() {
        return jdbc.queryForObject("""
                select work_days_per_year, hours_per_day, rest_day_rate, special_holiday_rate,
                       special_holiday_rest_rate, regular_holiday_rate, regular_holiday_rest_rate, overtime_rate,
                       overtime_premium_rate, night_differential_rate, require_separate_approver, updated_by,
                       updated_at, version
                from payroll_settings where id = 1
                """, (rs, n) -> new Row((Integer) rs.getObject(1, Integer.class), rs.getBigDecimal(2),
                rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6),
                rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getBigDecimal(10),
                rs.getBoolean(11), rs.getObject(12, UUID.class), rs.getTimestamp(13).toInstant(), rs.getLong(14)));
    }

    /** @return false when the version no longer matches */
    public boolean update(PayrollSettingsRequest r, UUID by) {
        return jdbc.update("""
                update payroll_settings set work_days_per_year = ?, hours_per_day = ?, rest_day_rate = ?,
                       special_holiday_rate = ?, special_holiday_rest_rate = ?, regular_holiday_rate = ?,
                       regular_holiday_rest_rate = ?, overtime_rate = ?, overtime_premium_rate = ?,
                       night_differential_rate = ?, require_separate_approver = ?, updated_by = ?,
                       version = version + 1
                where id = 1 and version = ?
                """, r.workDaysPerYear(), r.hoursPerDay(), r.restDayRate(), r.specialHolidayRate(),
                r.specialHolidayRestRate(), r.regularHolidayRate(), r.regularHolidayRestRate(), r.overtimeRate(),
                r.overtimePremiumRate(), r.nightDifferentialRate(), r.requireSeparateApprover(), by,
                r.version()) == 1;
    }
}
