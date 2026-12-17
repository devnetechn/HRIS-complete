package com.company.hris.desktop.util;

import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.company.hris.desktop.api.ApiException;

public final class ErrorMessages {

    private static final Logger log = LoggerFactory.getLogger(ErrorMessages.class);

    private ErrorMessages() {
    }

    /** User-facing text for a failure; unexpected errors are logged, not shown raw. */
    public static String describe(Throwable error) {
        if (error instanceof ApiException api) {
            if (api.problem() != null && api.problem().errors() != null && !api.problem().errors().isEmpty()) {
                return api.getMessage() + " " + api.problem().errors().stream()
                        .map(violation -> violation.field() + ": " + violation.message())
                        .collect(Collectors.joining("; "));
            }
            String reference = api.problem() != null && api.problem().correlationId() != null && api.status() >= 500
                    ? " (Reference: " + api.problem().correlationId() + ")"
                    : "";
            return api.getMessage() + reference;
        }
        log.error("Unexpected client error", error);
        return "Something went wrong. Please try again; if it persists, contact your administrator.";
    }
}
