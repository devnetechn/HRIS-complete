package com.company.hris.reports.api;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.company.hris.reports.application.AttendanceReports;
import com.company.hris.reports.application.PayrollReports;
import com.company.hris.reports.application.PeopleReports;
import com.company.hris.reports.application.ReportFormat;
import com.company.hris.reports.application.ReportRenderer;
import com.company.hris.reports.application.TimeChangeReports;

/**
 * Reports. Each report needs the read permission of its data. {@code format} is json (default, for the
 * screen), xlsx or pdf. No {@code produces}: the desktop asks for JSON and receives files as bytes.
 */
@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final PeopleReports people;
    private final AttendanceReports attendance;
    private final PayrollReports payroll;
    private final TimeChangeReports timeChanges;
    private final ReportRenderer renderer;
    private final Clock clock;

    public ReportController(PeopleReports people, AttendanceReports attendance, PayrollReports payroll,
                            TimeChangeReports timeChanges, ReportRenderer renderer, Clock clock) {
        this.people = people;
        this.attendance = attendance;
        this.payroll = payroll;
        this.timeChanges = timeChanges;
        this.renderer = renderer;
        this.clock = clock;
    }

    private static Map<String, Object> params(Object... pairs) {
        Map<String, Object> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    @GetMapping("/employees")
    @PreAuthorize("hasAuthority('EMPLOYEE_READ')")
    public ResponseEntity<?> employees(@RequestParam(required = false) String status,
                                       @RequestParam(required = false) UUID departmentId,
                                       @RequestParam(required = false) String format) {
        LocalDate today = LocalDate.now(clock.withZone(ReportFormat.MANILA));
        return renderer.render(people.masterlist(status, departmentId, today), format,
                params("status", status, "departmentId", departmentId));
    }

    @GetMapping("/attendance-summary")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public ResponseEntity<?> attendanceSummary(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                               @RequestParam(required = false) String format) {
        return renderer.render(attendance.summary(from, to), format, params("from", from, "to", to));
    }

    @GetMapping("/dtr")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public ResponseEntity<?> dtr(@RequestParam UUID employeeId,
                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                 @RequestParam(required = false) String format) {
        return renderer.render(attendance.dailyTimeRecord(employeeId, from, to), format,
                params("employeeId", employeeId, "from", from, "to", to));
    }

    @GetMapping("/late-undertime")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public ResponseEntity<?> lateUndertime(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                           @RequestParam(required = false) String format) {
        return renderer.render(attendance.lateUndertime(from, to), format, params("from", from, "to", to));
    }

    @GetMapping("/overtime")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public ResponseEntity<?> overtime(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                      @RequestParam(required = false) String format) {
        return renderer.render(attendance.overtime(from, to), format, params("from", from, "to", to));
    }

    @GetMapping("/time-changes")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public ResponseEntity<?> timeChanges(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                         @RequestParam(required = false) String format) {
        return renderer.render(timeChanges.timeChanges(from, to), format, params("from", from, "to", to));
    }

    @GetMapping("/leave")
    @PreAuthorize("hasAuthority('LEAVE_READ')")
    public ResponseEntity<?> leave(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                   @RequestParam(required = false) String status,
                                   @RequestParam(required = false) String format) {
        return renderer.render(people.leave(from, to, status), format, params("from", from, "to", to, "status", status));
    }

    @GetMapping("/payroll-register")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public ResponseEntity<?> payrollRegister(@RequestParam UUID runId, @RequestParam(required = false) String format) {
        return renderer.render(payroll.register(runId), format, params("runId", runId));
    }

    @GetMapping("/payroll-summary")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public ResponseEntity<?> payrollSummary(@RequestParam UUID runId, @RequestParam(required = false) String format) {
        return renderer.render(payroll.summary(runId), format, params("runId", runId));
    }

    @GetMapping("/contributions")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public ResponseEntity<?> contributions(@RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                                           @RequestParam String type,
                                           @RequestParam(required = false) String format) {
        return renderer.render(payroll.contributions(month, type), format, params("month", month, "type", type));
    }

    @GetMapping("/payroll-expenses")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public ResponseEntity<?> payrollExpenses(@RequestParam int year, @RequestParam(required = false) String format) {
        return renderer.render(payroll.monthlyExpenses(year), format, params("year", year));
    }

    @GetMapping("/thirteenth-month")
    @PreAuthorize("hasAuthority('PAYROLL_READ')")
    public ResponseEntity<?> thirteenthMonth(@RequestParam int year, @RequestParam(required = false) String format) {
        return renderer.render(payroll.thirteenthMonth(year), format, params("year", year));
    }

    @GetMapping("/audit")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    public ResponseEntity<?> audit(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                   @RequestParam(required = false) String action,
                                   @RequestParam(required = false) String actor,
                                   @RequestParam(required = false) String format) {
        return renderer.render(people.audit(from, to, blank(action), blank(actor)), format,
                params("from", from, "to", to, "action", action, "actor", actor));
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
