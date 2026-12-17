package com.company.hris.reports.application;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.payroll.application.PayrollSettingsService;
import com.company.hris.reports.domain.ReportTable;
import com.company.hris.reports.infrastructure.PdfReportWriter;
import com.company.hris.reports.infrastructure.XlsxReportWriter;
import com.company.hris.security.application.CurrentUser;

/** Sends a report as JSON for the screen, or as an Excel or PDF file. Every file export is audited. */
@Service
public class ReportRenderer {

    public static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final XlsxReportWriter xlsx;
    private final PdfReportWriter pdf;
    private final PayrollSettingsService company;
    private final AuditService audit;
    private final Clock clock;

    public ReportRenderer(XlsxReportWriter xlsx, PdfReportWriter pdf, PayrollSettingsService company,
                          AuditService audit, Clock clock) {
        this.xlsx = xlsx;
        this.pdf = pdf;
        this.company = company;
        this.audit = audit;
        this.clock = clock;
    }

    public ResponseEntity<?> render(ReportTable table, String format, Map<String, Object> parameters) {
        String kind = format == null ? "json" : format.toLowerCase(Locale.ROOT);
        if (kind.equals("json")) {
            return ResponseEntity.ok(ReportFormat.response(table));
        }
        if (!kind.equals("xlsx") && !kind.equals("pdf")) {
            throw new BusinessRuleException("INVALID_FORMAT", "Choose json, xlsx or pdf.");
        }
        var profile = company.company();
        String companyName = profile.exists() ? profile.registeredName() : "Company profile not set";
        String generated = "Generated " + ReportFormat.dateTime(clock.instant()) + " by "
                + CurrentUser.get().map(u -> u.username()).orElse("system");
        byte[] bytes = kind.equals("xlsx") ? xlsx.write(table, companyName, generated)
                : pdf.write(table, companyName, generated);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("report", table.code());
        details.put("format", kind);
        details.put("rows", table.rows().size());
        parameters.forEach((k, v) -> {
            if (v != null) {
                details.put(k, v.toString());
            }
        });
        audit.record(AuditEvent.of("REPORT_EXPORTED", AuditOutcome.SUCCESS).entity("REPORT", table.code())
                .details(details));
        String file = table.code() + "-" + clock.instant().atZone(ReportFormat.MANILA).toLocalDate() + "." + kind;
        return ResponseEntity.ok()
                .contentType(kind.equals("xlsx") ? XLSX : MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file).build().toString())
                .body(bytes);
    }
}
