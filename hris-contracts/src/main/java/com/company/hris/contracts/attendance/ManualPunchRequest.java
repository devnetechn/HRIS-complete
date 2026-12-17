package com.company.hris.contracts.attendance;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code punchTime} is local time in the company timezone (Asia/Manila). */
public record ManualPunchRequest(
        @NotNull LocalDateTime punchTime,
        @NotNull PunchType type,
        @NotBlank @Size(max = 300) String reason) {
}
