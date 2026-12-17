package com.company.hris.desktop.views.reports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.PermissionCodes;
import com.company.hris.contracts.reports.ReportColumn;
import com.company.hris.contracts.reports.ReportResponse;
import com.company.hris.desktop.app.AppEdition;

class ReportsViewTest {

    static ReportsView.Report report(String code) {
        return ReportsView.REPORTS.stream().filter(r -> r.code().equals(code)).findFirst().orElseThrow();
    }

    @Test
    void fileNamesSayWhatTheExportHolds() {
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("from", LocalDate.of(2026, 3, 1));
        range.put("to", LocalDate.of(2026, 3, 15));
        assertEquals("overtime-2026-03-01-to-2026-03-15.xlsx", ReportsView.fileName(report("overtime"), range, "xlsx"));
        assertEquals("contributions-sss-2026-02.pdf", ReportsView.fileName(report("contributions"),
                Map.of("month", YearMonth.of(2026, 2), "type", "SSS"), "pdf"));
        assertEquals("thirteenth-month-2026.xlsx", ReportsView.fileName(report("thirteenth-month"),
                Map.of("year", 2026), "xlsx"));
        UUID run = UUID.fromString("12345678-0000-0000-0000-000000000000");
        assertEquals("payroll-register-12345678.pdf", ReportsView.fileName(report("payroll-register"),
                Map.of("runId", run), "pdf"));
    }

    @Test
    void everyReportHasAUniqueEndpointAndAPermission() {
        Set<String> codes = new HashSet<>();
        for (ReportsView.Report r : ReportsView.REPORTS) {
            assertTrue(codes.add(r.code()), r.code());
            assertTrue(r.permission() != null && !r.permission().isBlank(), r.code());
        }
        assertEquals(13, codes.size());
    }

    @Test
    void onlyPermittedReportsAreOffered() {
        CurrentUserResponse none = new CurrentUserResponse(UUID.randomUUID(), "staff", "Staff", Set.of("EMPLOYEE"),
                Set.of(), false);
        CurrentUserResponse auditor = new CurrentUserResponse(UUID.randomUUID(), "audit", "Audit", Set.of("X"),
                Set.of(PermissionCodes.AUDIT_READ), false);
        assertEquals(false, ReportsView.anyAvailable(none, AppEdition.HR));
        assertEquals(true, ReportsView.anyAvailable(auditor, AppEdition.HR));
        // the audit report belongs to HR & Admin only
        assertEquals(false, ReportsView.anyAvailable(auditor, AppEdition.PAYROLL));
    }

    @Test
    void eachApplicationOffersOnlyItsOwnReportGroups() {
        Set<String> all = new HashSet<>();
        ReportsView.REPORTS.forEach(r -> all.add(r.permission()));
        CurrentUserResponse admin = new CurrentUserResponse(UUID.randomUUID(), "admin", "Admin", Set.of("ADMIN"),
                all, false);
        assertEquals(List.of("attendance-summary", "dtr", "late-undertime", "overtime", "time-changes"),
                ReportsView.offered(admin, AppEdition.TIMEKEEPING).stream().map(ReportsView.Report::code).toList());
        assertEquals(List.of("payroll-register", "payroll-summary", "contributions", "payroll-expenses",
                "thirteenth-month"),
                ReportsView.offered(admin, AppEdition.PAYROLL).stream().map(ReportsView.Report::code).toList());
        assertTrue(ReportsView.offered(admin, AppEdition.HR).stream().noneMatch(r -> r.group().equals("Payroll")));
    }

    @Test
    void columnWidthFollowsTheLongestValueWithinLimits() {
        ReportResponse r = new ReportResponse("T", List.of(), List.of(new ReportColumn("No.", false)),
                List.of(List.of("x".repeat(200)), List.of("y")), List.of(), List.of());
        assertEquals(320, ReportsView.width(r.columns().getFirst(), r, 0));
        ReportResponse small = new ReportResponse("T", List.of(), List.of(new ReportColumn("A", true)),
                List.of(List.of("1")), List.of(), List.of());
        assertEquals(70, ReportsView.width(small.columns().getFirst(), small, 0));
    }
}
