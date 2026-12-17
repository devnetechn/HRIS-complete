package com.company.hris.contracts.attendance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VoidPunchRequest(@NotBlank @Size(max = 300) String reason) {
}
