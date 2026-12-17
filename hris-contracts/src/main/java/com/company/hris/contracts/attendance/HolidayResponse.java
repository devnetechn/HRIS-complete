package com.company.hris.contracts.attendance;

import java.time.LocalDate;
import java.util.UUID;

public record HolidayResponse(UUID id, LocalDate date, String name, HolidayType type, long version) {
}
