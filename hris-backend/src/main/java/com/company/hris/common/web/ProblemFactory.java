package com.company.hris.common.web;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

public final class ProblemFactory {

    private ProblemFactory() {
    }

    public static ProblemDetail problem(HttpStatusCode status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("urn:hris:problem:" + code.toLowerCase().replace('_', '-')));
        problem.setProperty("code", code);
        problem.setProperty("correlationId", CorrelationIdFilter.current());
        return problem;
    }

    /** Plain map form, for writers outside Spring MVC (security entry points). */
    public static Map<String, Object> asMap(int status, String title, String code, String detail) {
        return Map.of(
                "type", "urn:hris:problem:" + code.toLowerCase().replace('_', '-'),
                "title", title,
                "status", status,
                "detail", detail,
                "code", code,
                "correlationId", String.valueOf(CorrelationIdFilter.current()),
                "errors", List.of());
    }
}
