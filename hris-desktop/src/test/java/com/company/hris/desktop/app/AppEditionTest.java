package com.company.hris.desktop.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.company.hris.desktop.app.AppEdition.Section;

class AppEditionTest {

    @Test
    void theStartupSettingChoosesTheApplication() {
        assertEquals(AppEdition.HR, AppEdition.fromProperty(null));
        assertEquals(AppEdition.HR, AppEdition.fromProperty(" "));
        assertEquals(AppEdition.PAYROLL, AppEdition.fromProperty("payroll"));
        assertEquals(AppEdition.TIMEKEEPING, AppEdition.fromProperty("TIMEKEEPING"));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> AppEdition.fromProperty("x"));
        assertEquals("Unknown hris.app value: x", e.getMessage());
    }

    @Test
    void eachApplicationLetsInOnlyItsRolesAndTheAdministrator() {
        assertTrue(AppEdition.TIMEKEEPING.allows(List.of("ADMIN")));
        assertTrue(AppEdition.PAYROLL.allows(List.of("ADMIN")));
        assertTrue(AppEdition.HR.allows(List.of("ADMIN")));
        assertTrue(AppEdition.PAYROLL.allows(List.of("ACCOUNTING")));
        assertTrue(AppEdition.PAYROLL.allows(List.of("PAYROLL")));
        assertFalse(AppEdition.PAYROLL.allows(List.of("SUPERVISOR")));
        assertFalse(AppEdition.PAYROLL.allows(List.of("TIMEKEEPING", "HR")));
        assertTrue(AppEdition.TIMEKEEPING.allows(List.of("HR", "TIMEKEEPING")));
        assertFalse(AppEdition.TIMEKEEPING.allows(List.of("PAYROLL")));
        assertTrue(AppEdition.HR.allows(List.of("EMPLOYEE")));
        assertFalse(AppEdition.HR.allows(List.of("TIMEKEEPING")));
        assertFalse(AppEdition.HR.allows(List.of()));
    }

    @Test
    void eachApplicationShowsOnlyItsModules() {
        assertFalse(AppEdition.HR.shows(Section.PAYROLL));
        assertTrue(AppEdition.HR.shows(Section.PEOPLE));
        assertTrue(AppEdition.HR.shows(Section.ADMINISTRATION));
        assertTrue(AppEdition.TIMEKEEPING.shows(Section.ATTENDANCE));
        assertFalse(AppEdition.TIMEKEEPING.shows(Section.PEOPLE));
        assertFalse(AppEdition.TIMEKEEPING.shows(Section.PAYROLL));
        assertTrue(AppEdition.PAYROLL.shows(Section.PAYROLL));
        assertFalse(AppEdition.PAYROLL.shows(Section.ATTENDANCE));
        assertFalse(AppEdition.PAYROLL.shows(Section.ADMINISTRATION));
        assertEquals(Set.of("Payroll"), AppEdition.PAYROLL.reportGroups());
        assertEquals(Set.of("Attendance"), AppEdition.TIMEKEEPING.reportGroups());
        assertEquals(Set.of("People", "Attendance", "Administration"), AppEdition.HR.reportGroups());
    }

    @Test
    void namesAndRefusalReadAsTheOwnerAsked() {
        assertEquals("HRIS HR & Admin", AppEdition.HR.displayName());
        assertEquals("HRIS Timekeeping", AppEdition.TIMEKEEPING.displayName());
        assertEquals("HRIS Payroll", AppEdition.PAYROLL.displayName());
        assertEquals("This account cannot use HRIS Payroll. Use the application for your role.",
                AppEdition.PAYROLL.refusal());
    }
}
