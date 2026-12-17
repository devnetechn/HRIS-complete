package com.company.hris.contracts.dashboard;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The dashboard. Each section is null when the user lacks the permission to read its data, so the
 * client shows only what the server allows.
 */
public record DashboardResponse(
        LocalDate date,
        Headcount headcount,
        Attendance attendance,
        List<AttendanceDay> attendanceTrend,
        Payroll payroll,
        Pending pending,
        List<Activity> recentActivity) {

    /** Needs EMPLOYEE_READ. */
    public record Headcount(int active, int suspended, int hiredThisMonth, int separatedThisMonth,
                            List<DepartmentCount> byDepartment) {
    }

    public record DepartmentCount(String department, int employees) {
    }

    /** Today, from the daily time record. Needs ATTENDANCE_READ. */
    public record Attendance(int scheduled, int present, int notYetIn, int absent, int late, int onLeave,
                             int restDay) {
    }

    /** Last 14 days. Needs ATTENDANCE_READ. */
    public record AttendanceDay(LocalDate date, int scheduled, int present, int absent, int late, int onLeave) {
    }

    /** Needs PAYROLL_READ. {@code next} is the earliest payroll not yet finalized, if any. */
    public record Payroll(PayrollRef next, PayrollRef lastFinalized, List<MonthCost> lastSixMonths) {
    }

    public record PayrollRef(UUID id, LocalDate startDate, LocalDate endDate, LocalDate payDate, String status,
                             int employees, BigDecimal netPay) {
    }

    /** Finalized payrolls by the month their period ends. */
    public record MonthCost(String month, BigDecimal grossPay, BigDecimal employerContributions, BigDecimal netPay) {
    }

    /** Work waiting for this user: leave needs LEAVE_APPROVE, payroll approval needs PAYROLL_APPROVE. */
    public record Pending(Integer leaveRequests, Integer payrollsToApprove) {
    }

    /** Needs AUDIT_READ. */
    public record Activity(Instant at, String user, String action, String outcome) {
    }
}
