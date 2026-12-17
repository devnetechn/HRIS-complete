package com.company.hris.attendance.domain;

import java.time.DayOfWeek;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Weekly rest days stored as a bit mask: bit 0 is Monday, bit 6 is Sunday. */
public final class RestDays {

    private RestDays() {
    }

    public static int toMask(Collection<DayOfWeek> days) {
        int mask = 0;
        for (DayOfWeek day : days) {
            mask |= 1 << (day.getValue() - 1);
        }
        if (mask == 0b111_1111) {
            throw new IllegalArgumentException("At least one work day is required.");
        }
        return mask;
    }

    public static Set<DayOfWeek> fromMask(int mask) {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (DayOfWeek day : DayOfWeek.values()) {
            if ((mask & (1 << (day.getValue() - 1))) != 0) {
                days.add(day);
            }
        }
        return days;
    }

    public static List<DayOfWeek> sortedList(int mask) {
        return List.copyOf(fromMask(mask));
    }

    public static boolean isRestDay(int mask, DayOfWeek day) {
        return (mask & (1 << (day.getValue() - 1))) != 0;
    }
}
