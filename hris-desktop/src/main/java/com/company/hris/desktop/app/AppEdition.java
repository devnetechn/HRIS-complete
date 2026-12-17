package com.company.hris.desktop.app;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Which of the three desktop applications this build is. Each package sets {@code hris.app} at startup,
 * so a timekeeping PC only ever opens the timekeeping modules. This keeps work separate and the screens
 * simple; the server still enforces every permission, whichever application sends the request.
 */
public enum AppEdition {

    HR("HRIS HR & Admin", Set.of("HR", "SUPERVISOR", "EMPLOYEE", "ADMIN"),
            EnumSet.of(Section.PEOPLE, Section.ATTENDANCE, Section.SHIFTS, Section.LEAVE, Section.ADMINISTRATION),
            Set.of("People", "Attendance", "Administration")),
    TIMEKEEPING("HRIS Timekeeping", Set.of("TIMEKEEPING", "ADMIN"),
            EnumSet.of(Section.ATTENDANCE, Section.SHIFTS),
            Set.of("Attendance")),
    PAYROLL("HRIS Payroll", Set.of("PAYROLL", "ACCOUNTING", "ADMIN"),
            EnumSet.of(Section.PAYROLL),
            Set.of("Payroll"));

    /** System property naming the application; set by the package, absent in development runs. */
    public static final String PROPERTY = "hris.app";

    /** The sidebar sections an application may show. The dashboard is always shown. */
    public enum Section { PEOPLE, ATTENDANCE, SHIFTS, LEAVE, PAYROLL, ADMINISTRATION }

    private final String displayName;
    private final Set<String> allowedRoles;
    private final Set<Section> sections;
    private final Set<String> reportGroups;

    AppEdition(String displayName, Set<String> allowedRoles, Set<Section> sections, Set<String> reportGroups) {
        this.displayName = displayName;
        this.allowedRoles = allowedRoles;
        this.sections = sections;
        this.reportGroups = reportGroups;
    }

    /** Blank means HR & Admin, so development runs keep working without the property. */
    public static AppEdition fromProperty(String value) {
        if (value == null || value.isBlank()) {
            return HR;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown hris.app value: " + value);
        }
    }

    public String displayName() {
        return displayName;
    }

    public Set<String> allowedRoles() {
        return allowedRoles;
    }

    public boolean allows(Collection<String> roleCodes) {
        return roleCodes != null && roleCodes.stream().anyMatch(allowedRoles::contains);
    }

    public boolean shows(Section section) {
        return sections.contains(section);
    }

    public Set<String> reportGroups() {
        return reportGroups;
    }

    public String refusal() {
        return "This account cannot use " + displayName + ". Use the application for your role.";
    }
}
