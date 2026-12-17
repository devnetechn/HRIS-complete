package com.company.hris.contracts.common;

import java.util.List;

/**
 * Client-side view of an RFC 9457 problem document returned by the API.
 */
public record ProblemResponse(
        String type,
        String title,
        int status,
        String detail,
        String instance,
        String code,
        String correlationId,
        List<FieldViolation> errors) {

    public record FieldViolation(String field, String message) {
    }
}
