package com.company.hris.desktop.api;

import com.company.hris.contracts.common.ProblemResponse;

/** A failed API call, carrying the server's problem document when one was returned. */
public class ApiException extends RuntimeException {

    private final int status;
    private final ProblemResponse problem;

    public ApiException(int status, ProblemResponse problem, String fallbackMessage) {
        super(problem != null && problem.detail() != null ? problem.detail() : fallbackMessage);
        this.status = status;
        this.problem = problem;
    }

    public ApiException(String message, Throwable cause) {
        super(message, cause);
        this.status = 0;
        this.problem = null;
    }

    /** HTTP status, or 0 when the server could not be reached. */
    public int status() {
        return status;
    }

    public String code() {
        return problem == null ? null : problem.code();
    }

    public ProblemResponse problem() {
        return problem;
    }

    public boolean isUnauthenticated() {
        return status == 401;
    }

    public boolean isConnectionFailure() {
        return status == 0;
    }
}
