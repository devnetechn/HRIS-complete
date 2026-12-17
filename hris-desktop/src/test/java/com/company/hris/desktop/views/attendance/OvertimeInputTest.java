package com.company.hris.desktop.views.attendance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class OvertimeInputTest {

    @Test
    void parsesHoursAndMinutes() {
        assertEquals(90, OvertimeDialog.parseMinutes("1:30"));
        assertEquals(45, OvertimeDialog.parseMinutes("0:45"));
        assertEquals(75, OvertimeDialog.parseMinutes("75"));
        assertThrows(IllegalArgumentException.class, () -> OvertimeDialog.parseMinutes("1:75"));
        assertThrows(IllegalArgumentException.class, () -> OvertimeDialog.parseMinutes("0:00"));
        assertThrows(IllegalArgumentException.class, () -> OvertimeDialog.parseMinutes("1:2:3"));
        assertThrows(IllegalArgumentException.class, () -> OvertimeDialog.parseMinutes("abc"));
        assertThrows(IllegalArgumentException.class, () -> OvertimeDialog.parseMinutes(""));
    }
}
