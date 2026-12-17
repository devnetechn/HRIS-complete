package com.company.hris.contracts.leave;

/** @param skipped employees who already had the yearly credit */
public record BulkLeaveCreditResult(int credited, int skipped) {
}
