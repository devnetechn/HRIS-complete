package com.company.hris.desktop.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.Test;

class TimeFormatTest {

    @Test
    void parsesTwentyFourAndTwelveHourTimes() {
        assertEquals(LocalTime.of(8, 0), Format.parseTime("8:00"));
        assertEquals(LocalTime.of(17, 30), Format.parseTime(" 17:30 "));
        assertEquals(LocalTime.of(17, 30), Format.parseTime("5:30 pm"));
        assertEquals(LocalTime.of(0, 15), Format.parseTime("12:15AM"));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> Format.parseTime("25:00"));
        assertEquals("\"25:00\" is not a valid time. Use 24-hour time such as 08:00 or 17:30.", error.getMessage());
        assertThrows(IllegalArgumentException.class, () -> Format.parseTime(""));
    }

    @Test
    void formatsMinutesAsHoursAndMinutes() {
        assertEquals("", Format.minutes(0));
        assertEquals("0:05", Format.minutes(5));
        assertEquals("7:50", Format.minutes(470));
        assertEquals("80:00", Format.minutes(4800));
    }

    @Test
    void marksTimesOnTheFollowingDay() {
        LocalDate workDate = LocalDate.of(2026, 3, 2);
        assertEquals("10:00 PM", Format.time(Instant.parse("2026-03-02T14:00:00Z"), workDate));
        assertEquals("6:00 AM +1", Format.time(Instant.parse("2026-03-02T22:00:00Z"), workDate));
        assertEquals("", Format.time(null, workDate));
        assertEquals("Mon, Mar 2", Format.day(workDate));
    }
}
