package com.company.hris.common.error;

import org.springframework.http.HttpStatus;

public class ConflictException extends ApiException {

    public ConflictException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }

    public static ConflictException staleVersion() {
        return new ConflictException("CONCURRENT_UPDATE",
                "This record was changed by another user. Reload it and try again.");
    }

    /** Throws when the client's version (from its last read) no longer matches the stored one. */
    public static void requireVersion(Long expected, long actual) {
        if (expected == null || expected != actual) {
            throw staleVersion();
        }
    }
}
