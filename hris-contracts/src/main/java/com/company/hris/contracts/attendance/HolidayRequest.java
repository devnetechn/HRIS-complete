package com.company.hris.contracts.attendance;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record HolidayRequest(
        @NotNull LocalDate date,
        @NotBlank @Size(max = 120) String name,
        @NotNull HolidayType type,
        Long version) {
}
