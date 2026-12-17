package com.company.hris.common.error;

import org.springframework.http.HttpStatus;

/**
 * Base type for expected, user-facing failures. {@code code} is a stable machine-readable
 * identifier the desktop client can switch on; the message is safe to show to users.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
