package com.company.hris.reports.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.common.error.NotFoundException;
import com.company.hris.contracts.attendance.DtrDayResponse;
import com.company.hris.contracts.attendance.DtrResponse;
import com.company.hris.contracts.attendance.DtrStatus;
import com.company.hris.contracts.attendance.DtrTotals;
import com.company.hris.attendance.application.DtrService;
import com.company.hris.employee.application.EmployeeDirectory;
import com.company.hris.employee.application.EmployeeDirectory.PayrollProfile;
import com.company.hris.reports.domain.ReportTable;
import com.company.hris.reports.domain.ReportTable.Kind;

/** Reports computed from the daily time record. The DTR is not stored, so these compute it on request. */
@Service
public class AttendanceReports {

    /** Attendance for everyone is computed per employee; a quarter keeps the request short. */
    static final int MAX_DAYS_ALL = 93;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH);

    private final DtrService dtr;
    private final EmployeeDirectory employees;

    public AttendanceReports(DtrService dtr, EmployeeDirectory employees) {
        this.dtr = dtr;
        this.employees = employees;
    }

    private List<DtrResponse> everyone(LocalDate from, LocalDate to, UUID employeeId) {
        List<PayrollProfile> people;
        if (employeeId != null) {
            if (!employees.exists(employeeId)) {
                throw new NotFoundException("Employee");
            }
            people = new ArrayList<>(employees.profiles(List.of(employeeId)).values());
        } else {
            people = new ArrayList<>(employees.employedDuring(from, to));
        }
        people.sort(Comparator.comparing(PayrollProfile::name));
        List<DtrResponse> records = new ArrayList<>();
        for (PayrollProfile person : people) {
            records.add(dtr.dtr(person.id(), from, to));
        }
        return records;
    }

    private static String range(LocalDate from, LocalDate to) {
        return ReportFormat.date(from) + " to " + ReportFormat.date(to);
    }

    @Transactional(readOnly = true)
    public ReportTable summary(LocalDate from, LocalDate to) {
        ReportRanges.require(from, to, MAX_DAYS_ALL);
        ReportTable table = new ReportTable("attendance-summary", "Attendance Summary").landscape()
                .subtitle(range(from, to));
        table.column("Employee no.", Kind.TEXT, 11).column("Name", Kind.TEXT, 22)
                .column("Present", Kind.INTEGER, 7).column("Absent", Kind.INTEGER, 7)
                .column("One punch", Kind.INTEGER, 7).column("Late", Kind.MINUTES, 7)
                .column("Times late", Kind.INTEGER, 7).column("Undertime", Kind.MINUTES, 8)
                .column("Overtime", Kind.MINUTES, 8).column("Approved OT", Kind.MINUTES, 8)
                .column("Night diff", Kind.MINUTES, 7).column("Rest days worked", Kind.INTEGER, 8)
                .column("Holidays worked", Kind.INTEGER, 8).column("Paid leave", Kind.NUMBER, 7)
                .column("Unpaid leave", Kind.NUMBER, 7);
        for (DtrResponse record : everyone(from, to, null)) {
            DtrTotals t = record.totals();
            long timesLate = record.days().stream().filter(d -> d.lateMinutes() > 0).count();
            int approved = record.days().stream().mapToInt(DtrDayResponse::approvedOvertimeMinutes).sum();
            table.row(record.employeeNumber(), record.employeeName(), t.daysPresent(), t.daysAbsent(),
                    t.daysIncomplete(), t.lateMinutes(), timesLate, t.undertimeMinutes(), t.overtimeMinutes(), approved,
                    t.nightRegularMinutes() + t.nightOvertimeMinutes(), t.restDaysWorked(), t.holidaysWorked(),
                    t.paidLeaveDays(), t.unpaidLeaveDays());
        }
        table.note("Times are hours:minutes. Days with one punch only count as absent in payroll. "
                + "Only approved overtime is paid.");
        return table;
    }

    @Transactional(readOnly = true)
    public ReportTable dailyTimeRecord(UUID employeeId, LocalDate from, LocalDate to) {
        ReportRanges.require(from, to, 31);
        DtrResponse record = everyone(from, to, employeeId).getFirst();
        ReportTable table = new ReportTable("dtr", "Daily Time Record")
                .subtitle(record.employeeNumber() + "  " + record.employeeName())
                .subtitle(range(from, to));
        table.column("Date", Kind.DATE, 11).column("Day", Kind.TEXT, 5).column("Status", Kind.TEXT, 16)
                .column("Shift", Kind.TEXT, 8).column("Time in", Kind.TEXT, 9).column("Time out", Kind.TEXT, 9)
                .column("Regular", Kind.MINUTES, 7).column("Late", Kind.MINUTES, 6).column("Undertime", Kind.MINUTES, 7)
                .column("Overtime", Kind.MINUTES, 7).column("Approved OT", Kind.MINUTES, 7)
                .column("Leave", Kind.TEXT, 8);
        for (DtrDayResponse d : record.days()) {
            table.row(d.date(), DAY.format(d.date()), status(d), d.shiftCode(), time(d.timeIn()), time(d.timeOut()),
                    d.regularMinutes(), d.lateMinutes(), d.undertimeMinutes(), d.overtimeMinutes(),
                    d.approvedOvertimeMinutes(),
                    d.leaveCode() == null ? null : d.leaveCode() + " " + d.leaveDays().stripTrailingZeros().toPlainString());
        }
        table.note("I certify that this is a true record of the hours I worked.");
        table.note("Employee signature: ______________________     Verified by: ______________________");
        return table;
    }

    @Transactional(readOnly = true)
    public ReportTable lateUndertime(LocalDate from, LocalDate to) {
        ReportRanges.require(from, to, MAX_DAYS_ALL);
        ReportTable table = new ReportTable("late-undertime", "Late and Undertime Report").landscape()
                .subtitle(range(from, to));
        table.column("Date", Kind.DATE, 11).column("Employee no.", Kind.TEXT, 11).column("Name", Kind.TEXT, 24)
                .column("Shift", Kind.TEXT, 13).column("Time in", Kind.TEXT, 9).column("Time out", Kind.TEXT, 9)
                .column("Late", Kind.MINUTES, 7).column("Undertime", Kind.MINUTES, 8);
        List<Object[]> rows = new ArrayList<>();
        for (DtrResponse record : everyone(from, to, null)) {
            for (DtrDayResponse d : record.days()) {
                if (d.lateMinutes() > 0 || d.undertimeMinutes() > 0) {
                    rows.add(new Object[] {d.date(), record.employeeNumber(), record.employeeName(), shift(d),
                            time(d.timeIn()), time(d.timeOut()), d.lateMinutes(), d.undertimeMinutes()});
                }
            }
        }
        rows.sort(Comparator.comparing((Object[] r) -> (LocalDate) r[0]).thenComparing(r -> (String) r[2]));
        rows.forEach(table::row);
        table.note("Late and undertime are after the shift's grace period.");
        return table;
    }

    @Transactional(readOnly = true)
    public ReportTable overtime(LocalDate from, LocalDate to) {
        ReportRanges.require(from, to, MAX_DAYS_ALL);
        ReportTable table = new ReportTable("overtime", "Overtime Report").landscape().subtitle(range(from, to));
        table.column("Date", Kind.DATE, 11).column("Employee no.", Kind.TEXT, 11).column("Name", Kind.TEXT, 24)
                .column("Day", Kind.TEXT, 16).column("Time out", Kind.TEXT, 9).column("Overtime", Kind.MINUTES, 8)
                .column("Approved", Kind.MINUTES, 8).column("Not approved", Kind.MINUTES, 8);
        List<Object[]> rows = new ArrayList<>();
        for (DtrResponse record : everyone(from, to, null)) {
            for (DtrDayResponse d : record.days()) {
                if (d.overtimeMinutes() > 0) {
                    rows.add(new Object[] {d.date(), record.employeeNumber(), record.employeeName(), status(d),
                            time(d.timeOut()), d.overtimeMinutes(), d.approvedOvertimeMinutes(),
                            d.overtimeMinutes() - d.approvedOvertimeMinutes()});
                }
            }
        }
        rows.sort(Comparator.comparing((Object[] r) -> (LocalDate) r[0]).thenComparing(r -> (String) r[2]));
        rows.forEach(table::row);
        table.note("Overtime is time worked after the shift ends. Payroll pays only the approved part.");
        return table;
    }

    private static String shift(DtrDayResponse d) {
        if (d.shiftStart() == null) {
            return d.shiftCode();
        }
        return TIME.format(d.shiftStart()) + "-" + TIME.format(d.shiftEnd());
    }

    private static String time(Instant instant) {
        return instant == null ? null : TIME.format(instant.atZone(ReportFormat.MANILA));
    }

    private static String status(DtrDayResponse d) {
        String text = PeopleReports.label(d.status().name());
        if ((d.status() == DtrStatus.HOLIDAY || d.status() == DtrStatus.HOLIDAY_WORKED) && d.holidayName() != null) {
            return text + ": " + d.holidayName();
        }
        if (d.restDay() && d.status() != DtrStatus.REST_DAY) {
            return text + " (rest day)";
        }
        return text;
    }
}
