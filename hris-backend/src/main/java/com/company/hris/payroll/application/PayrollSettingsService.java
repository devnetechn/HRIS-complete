package com.company.hris.payroll.application;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.ConflictException;
import com.company.hris.contracts.payroll.CompanyProfileRequest;
import com.company.hris.contracts.payroll.CompanyProfileResponse;
import com.company.hris.contracts.payroll.PayrollSettingsRequest;
import com.company.hris.contracts.payroll.PayrollSettingsResponse;
import com.company.hris.payroll.domain.PayRules;
import com.company.hris.payroll.infrastructure.CompanyProfileStore;
import com.company.hris.payroll.infrastructure.PayrollSettingsStore;
import com.company.hris.security.application.CurrentUser;
import com.company.hris.security.application.UserDirectory;

/** Payroll settings and the company profile printed on payslips. */
@Service
public class PayrollSettingsService {

    private final PayrollSettingsStore settings;
    private final CompanyProfileStore company;
    private final UserDirectory userDirectory;
    private final AuditService audit;

    public PayrollSettingsService(PayrollSettingsStore settings, CompanyProfileStore company,
                                  UserDirectory userDirectory, AuditService audit) {
        this.settings = settings;
        this.company = company;
        this.userDirectory = userDirectory;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public PayrollSettingsResponse get() {
        PayrollSettingsStore.Row r = settings.get();
        String updatedBy = r.updatedBy() == null ? null
                : userDirectory.usernames(List.of(r.updatedBy())).get(r.updatedBy());
        return new PayrollSettingsResponse(r.workDaysPerYear(), r.hoursPerDay(), r.restDayRate(),
                r.specialHolidayRate(), r.specialHolidayRestRate(), r.regularHolidayRate(),
                r.regularHolidayRestRate(), r.overtimeRate(), r.overtimePremiumRate(), r.nightDifferentialRate(),
                r.requireSeparateApprover(), updatedBy, r.updatedAt(), r.version());
    }

    @Transactional
    public PayrollSettingsResponse update(PayrollSettingsRequest request) {
        PayrollSettingsResponse before = get();
        ConflictException.requireVersion(request.version(), before.version());
        if (!settings.update(request, CurrentUser.idOrNull())) {
            throw ConflictException.staleVersion();
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("workDaysPerYear", request.workDaysPerYear());
        details.put("hoursPerDay", request.hoursPerDay());
        details.put("overtimeRate", request.overtimeRate());
        details.put("requireSeparateApprover", request.requireSeparateApprover());
        details.put("previousWorkDaysPerYear", before.workDaysPerYear() == null ? "not set" : before.workDaysPerYear());
        audit.record(AuditEvent.of("PAYROLL_SETTINGS_UPDATED", AuditOutcome.SUCCESS)
                .entity("PAYROLL_SETTINGS", 1).details(details));
        return get();
    }

    /** The rules a computation uses; payroll cannot run until the work days per year are set. */
    @Transactional(readOnly = true)
    public PayRules rules() {
        PayrollSettingsStore.Row r = settings.get();
        if (r.workDaysPerYear() == null) {
            throw new BusinessRuleException("PAYROLL_SETTINGS_REQUIRED",
                    "Set the payroll settings (work days per year) before computing payroll.");
        }
        return new PayRules(r.workDaysPerYear(), r.hoursPerDay(), r.restDayRate(), r.specialHolidayRate(),
                r.specialHolidayRestRate(), r.regularHolidayRate(), r.regularHolidayRestRate(), r.overtimeRate(),
                r.overtimePremiumRate(), r.nightDifferentialRate());
    }

    @Transactional(readOnly = true)
    public boolean requireSeparateApprover() {
        return settings.get().requireSeparateApprover();
    }

    @Transactional(readOnly = true)
    public CompanyProfileResponse company() {
        return company.get()
                .map(p -> new CompanyProfileResponse(true, p.registeredName(), p.tradeName(), p.tin(),
                        p.sssEmployerNo(), p.philhealthEmployerNo(), p.pagibigEmployerNo(), p.addressLine(), p.city(),
                        p.province(), p.postalCode(), p.phone(), p.email()))
                .orElse(new CompanyProfileResponse(false, null, null, null, null, null, null, null, null, null,
                        null, null, null));
    }

    @Transactional
    public CompanyProfileResponse saveCompany(CompanyProfileRequest request) {
        CompanyProfileRequest trimmed = new CompanyProfileRequest(request.registeredName().trim(),
                blank(request.tradeName()), blank(request.tin()), blank(request.sssEmployerNo()),
                blank(request.philhealthEmployerNo()), blank(request.pagibigEmployerNo()),
                blank(request.addressLine()), blank(request.city()), blank(request.province()),
                blank(request.postalCode()), blank(request.phone()), blank(request.email()));
        company.save(trimmed);
        audit.record(AuditEvent.of("COMPANY_PROFILE_UPDATED", AuditOutcome.SUCCESS)
                .entity("COMPANY_PROFILE", 1).details(Map.of("registeredName", trimmed.registeredName())));
        return company();
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
