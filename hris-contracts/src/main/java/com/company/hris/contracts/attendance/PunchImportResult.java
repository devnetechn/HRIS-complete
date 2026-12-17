package com.company.hris.contracts.attendance;

import java.util.List;
import java.util.UUID;

/**
 * Outcome of a CSV import. An import is all-or-nothing: when {@code errors} is not empty nothing was
 * stored and {@code committed} is false. Rows identical to stored punches are counted as duplicates.
 */
public record PunchImportResult(UUID batchId, String fileName, int totalRows, int inserted, int duplicates,
                                boolean committed, List<RowError> errors) {

    public record RowError(int line, String message) {
    }
}
