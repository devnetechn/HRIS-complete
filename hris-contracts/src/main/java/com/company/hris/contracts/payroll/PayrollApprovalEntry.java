package com.company.hris.contracts.payroll;

import java.time.Instant;

public record PayrollApprovalEntry(PayrollAction action, String note, String actor, Instant actedAt) {
}
