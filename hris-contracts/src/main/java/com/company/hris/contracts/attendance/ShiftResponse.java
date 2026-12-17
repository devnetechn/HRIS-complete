package com.company.hris.contracts.attendance;

import java.time.LocalTime;
import java.util.UUID;

/** {@code scheduledMinutes} is the paid length of the shift: its span less the break. */
public record ShiftResponse(UUID id, String code, String name, LocalTime startTime, LocalTime endTime,
                            LocalTime breakStart, int breakMinutes, int graceMinutes, int scheduledMinutes,
                            boolean overnight, boolean active, long version) {
}
