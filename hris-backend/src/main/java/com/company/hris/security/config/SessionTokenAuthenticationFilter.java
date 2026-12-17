package com.company.hris.security.config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.company.hris.security.application.AuthenticatedUser;
import com.company.hris.security.application.SessionAuthenticator;

/**
 * Authenticates "Authorization: Bearer &lt;token&gt;" requests. Requests without a valid token pass
 * through unauthenticated and are rejected later by the authorization rules.
 */
public class SessionTokenAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    /** Endpoints a user who must change their password is still allowed to call. */
    private static final Set<String> PASSWORD_CHANGE_ALLOWED = Set.of(
            "/api/v1/auth/me", "/api/v1/auth/change-password", "/api/v1/auth/logout");

    private final SessionAuthenticator authenticator;
    private final ProblemResponseWriter problemWriter;

    public SessionTokenAuthenticationFilter(SessionAuthenticator authenticator, ProblemResponseWriter problemWriter) {
        this.authenticator = authenticator;
        this.problemWriter = problemWriter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            chain.doFilter(request, response);
            return;
        }

        Optional<AuthenticatedUser> principal = authenticator.authenticate(header.substring(BEARER_PREFIX.length()).trim());
        if (principal.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }

        AuthenticatedUser user = principal.get();
        if (user.passwordChangeRequired() && !PASSWORD_CHANGE_ALLOWED.contains(request.getRequestURI())) {
            problemWriter.write(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden", "PASSWORD_CHANGE_REQUIRED",
                    "You must change your password before continuing.");
            return;
        }

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, authorities(user)));
        SecurityContextHolder.setContext(context);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static List<GrantedAuthority> authorities(AuthenticatedUser user) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        user.permissions().forEach(code -> authorities.add(new SimpleGrantedAuthority(code)));
        user.roles().forEach(code -> authorities.add(new SimpleGrantedAuthority("ROLE_" + code)));
        return authorities;
    }
}
