package com.company.hris.payroll.application;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.config.HrisProperties;
import com.company.hris.contracts.payroll.CompanyProfileResponse;
import com.company.hris.contracts.payroll.PayLineCategory;
import com.company.hris.contracts.payroll.PayLineResponse;
import com.company.hris.contracts.payroll.PayrollDetailResponse;
import com.company.hris.contracts.payroll.PayrollRunResponse;
import com.company.hris.contracts.payroll.PayrollStatus;
import com.company.hris.security.application.CurrentUser;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.pdf.JRPdfExporter;

/** Payslip PDFs from the reports/payslip.jrxml template, one page per employee. */
@Service
public class PayslipService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a", Locale.ENGLISH);

    private final PayrollRunService runs;
    private final PayrollSettingsService settings;
    private final AuditService audit;
    private final Clock clock;
    private final ZoneId zone;
    private volatile JasperReport template;

    public PayslipService(PayrollRunService runs, PayrollSettingsService settings, AuditService audit, Clock clock,
                          HrisProperties properties) {
        this.runs = runs;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
        this.zone = properties.timezone();
    }

    /** @param employeeId one employee's payslip, or every employee's when null */
    @Transactional(readOnly = true)
    public byte[] payslips(UUID runId, UUID employeeId) {
        PayrollRunResponse run = runs.get(runId);
        if (run.status() == PayrollStatus.CANCELLED) {
            throw new BusinessRuleException("PAYROLL_CANCELLED", "A cancelled payroll has no payslips.");
        }
        CompanyProfileResponse company = settings.company();
        if (!company.exists()) {
            throw new BusinessRuleException("COMPANY_PROFILE_REQUIRED",
                    "Enter the company profile first; payslips show the company's name and address.");
        }
        List<PayrollDetailResponse> details = runs.detailsWithLines(runId, employeeId);
        if (details.isEmpty()) {
            throw employeeId == null
                    ? new BusinessRuleException("PAYROLL_NOT_COMPUTED", "Compute the payroll first.")
                    : new NotFoundException("Payslip");
        }
        String generatedBy = CurrentUser.get().map(u -> u.username()).orElse("system");
        try {
            JasperReport report = template();
            List<JasperPrint> prints = new ArrayList<>();
            for (PayrollDetailResponse d : details) {
                prints.add(JasperFillManager.fillReport(report, parameters(run, company, d, generatedBy),
                        new JRMapCollectionDataSource(rows(d))));
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            JRPdfExporter exporter = new JRPdfExporter();
            exporter.setExporterInput(SimpleExporterInput.getInstance(prints));
            exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
            exporter.exportReport();
            Map<String, Object> details2 = new HashMap<>();
            details2.put("employees", details.size());
            details2.put("status", run.status().name());
            if (employeeId != null) {
                details2.put("employeeId", employeeId.toString());
            }
            audit.record(AuditEvent.of("PAYSLIPS_GENERATED", AuditOutcome.SUCCESS).entity("PAYROLL_RUN", runId)
                    .details(details2));
            return out.toByteArray();
        } catch (JRException e) {
            throw new IllegalStateException("Payslip generation failed", e);
        }
    }

    private JasperReport template() throws JRException {
        JasperReport compiled = template;
        if (compiled == null) {
            synchronized (this) {
                compiled = template;
                if (compiled == null) {
                    try (InputStream in = getClass().getResourceAsStream("/reports/payslip.jrxml")) {
                        if (in == null) {
                            throw new IllegalStateException("reports/payslip.jrxml is missing");
                        }
                        compiled = JasperCompileManager.compileReport(in);
                    } catch (java.io.IOException e) {
                        throw new IllegalStateException(e);
                    }
                    template = compiled;
                }
            }
        }
        return compiled;
    }

    private Map<String, Object> parameters(PayrollRunResponse run, CompanyProfileResponse c, PayrollDetailResponse d,
                                           String generatedBy) {
        Map<String, Object> p = new HashMap<>();
        p.put("companyName", c.registeredName());
        String address = Stream.of(c.addressLine(), c.city(), c.province(), c.postalCode())
                .filter(s -> s != null && !s.isBlank()).collect(Collectors.joining(", "));
        p.put("companyLines", Stream.of(c.tradeName(), address, c.tin() == null ? null : "TIN " + c.tin())
                .filter(s -> s != null && !s.isBlank()).collect(Collectors.joining("\n")));
        p.put("statusText", run.status() == PayrollStatus.FINALIZED ? null
                : run.status().name().charAt(0) + run.status().name().substring(1).toLowerCase(Locale.ROOT)
                + " payroll, not final");
        p.put("periodText", "Pay period " + DATE.format(run.startDate()) + " to " + DATE.format(run.endDate()));
        p.put("payDateText", "Pay date " + DATE.format(run.payDate()));
        p.put("employeeNumber", d.employeeNumber());
        p.put("employeeName", d.employeeName());
        p.put("department", d.departmentName());
        p.put("position", d.positionTitle());
        p.put("rateText", String.format(Locale.ENGLISH, "%,.2f %s", d.rateAmount(),
                d.rateType().name().toLowerCase(Locale.ROOT)));
        p.put("attendanceText", String.format(Locale.ENGLISH, "%s days worked, %s absent%n%d min late or undertime",
                plain(d.daysWorked()), plain(d.daysAbsent()), d.lateUndertimeMinutes()));
        p.put("grossPay", d.grossPay());
        p.put("totalDeductions", d.employeeContributions().add(d.withholdingTax()).add(d.otherDeductions()));
        p.put("netPay", d.netPay());
        p.put("employerShare", d.employerContributions());
        p.put("generatedText", "Generated " + TIME.format(clock.instant().atZone(zone)) + " by " + generatedBy
                + ". Computer-generated; no signature needed.");
        return p;
    }

    private static List<Map<String, ?>> rows(PayrollDetailResponse d) {
        List<Map<String, ?>> rows = new ArrayList<>();
        for (PayLineResponse l : d.lines()) {
            String section = switch (l.category()) {
                case EARNING -> "Earnings";
                case CONTRIBUTION, TAX, DEDUCTION -> "Deductions";
                case EMPLOYER -> null;
            };
            if (section == null) {
                continue;
            }
            Map<String, Object> row = new HashMap<>();
            row.put("section", section);
            row.put("label", l.category() == PayLineCategory.CONTRIBUTION ? l.label() + " contribution" : l.label());
            row.put("quantity", l.quantity() == null ? null
                    : plain(l.quantity()) + unit(l.unit(), l.quantity()));
            row.put("amount", l.amount());
            rows.add(row);
        }
        // earnings first: the report groups consecutive rows
        rows.sort((a, b) -> Boolean.compare("Deductions".equals(a.get("section")),
                "Deductions".equals(b.get("section"))));
        return rows;
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private static String unit(String unit, BigDecimal quantity) {
        boolean one = quantity.compareTo(BigDecimal.ONE) == 0;
        return "HOURS".equals(unit) ? (one ? " hr" : " hrs") : (one ? " day" : " days");
    }
}
