package com.company.hris.common.web;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Network origin of a request, recorded on sessions and audit entries. The server is reached
 * directly on the company LAN, so forwarded-for headers are deliberately not trusted.
 */
public record ClientInfo(String ipAddress, String userAgent) {

    public static ClientInfo from(HttpServletRequest request) {
        String agent = request.getHeader("User-Agent");
        if (agent != null && agent.length() > 255) {
            agent = agent.substring(0, 255);
        }
        return new ClientInfo(request.getRemoteAddr(), agent);
    }
}
