package com.company.hris.contracts.leave;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Approve, reject or cancel a leave. {@code note} is required to reject or cancel.
 * {@code version} is the version last read, so two people cannot decide the same leave at once.
 */
public record LeaveActionRequest(@Size(max = 500) String note, @NotNull Long version) {
}
