package com.company.hris.security.application;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditActions;
import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.common.error.NotFoundException;
import com.company.hris.common.web.ClientInfo;
import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.LoginResponse;
import com.company.hris.security.config.SecurityProperties;
import com.company.hris.security.domain.UserAccount;
import com.company.hris.security.domain.UserSession;
import com.company.hris.security.infrastructure.UserAccountRepository;
import com.company.hris.security.infrastructure.UserSessionRepository;

@Service
public class AuthenticationService {

    private static final Pattern USERNAME_FORMAT = Pattern.compile("^[a-z0-9._-]{3,64}$");

    private final UserAccountRepository users;
    private final UserSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AuditService audit;
    private final SecurityProperties properties;
    private final Clock clock;
    /** Compared against when the user does not exist, so response time does not reveal that. */
    private final String timingEqualizerHash;

    public AuthenticationService(UserAccountRepository users, UserSessionRepository sessions,
                                 PasswordEncoder passwordEncoder, PasswordPolicy passwordPolicy,
                                 AuditService audit, SecurityProperties properties, Clock clock) {
        this.users = users;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
        this.timingEqualizerHash = passwordEncoder.encode(SessionTokens.newToken());
    }

    public static String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional(noRollbackFor = AuthenticationFailedException.class)
    public LoginResponse login(String rawUsername, String password, ClientInfo client) {
        String username = normalizeUsername(rawUsername);
        Instant now = clock.instant();
        Optional<UserAccount> candidate = USERNAME_FORMAT.matcher(username).matches()
                ? users.findByUsername(username)
                : Optional.empty();

        if (candidate.isEmpty()) {
            passwordEncoder.matches(password, timingEqualizerHash);
            auditLoginFailure(null, USERNAME_FORMAT.matcher(username).matches() ? username : null,
                    "UNKNOWN_USER", client);
            throw new AuthenticationFailedException();
        }

        UserAccount user = candidate.get();
        if (user.isLocked(now)) {
            auditLoginFailure(user.getId(), user.getUsername(), "ACCOUNT_LOCKED", client);
            throw new AuthenticationFailedException();
        }
        if (!user.isActive()) {
            passwordEncoder.matches(password, timingEqualizerHash);
            auditLoginFailure(user.getId(), user.getUsername(), "ACCOUNT_DISABLED", client);
            throw new AuthenticationFailedException();
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            boolean lockedNow = user.registerFailedLogin(now, properties.lockoutMaxAttempts(),
                    properties.lockoutDuration());
            auditLoginFailure(user.getId(), user.getUsername(), "BAD_PASSWORD", client);
            if (lockedNow) {
                audit.record(AuditEvent.of(AuditActions.ACCOUNT_LOCKED, AuditOutcome.SUCCESS)
                        .actor(user.getId(), user.getUsername())
                        .entity("USER", user.getId())
                        .details(Map.of("lockedUntil", user.getLockedUntil().toString()))
                        .ip(client.ipAddress()));
            }
            throw new AuthenticationFailedException();
        }

        user.registerSuccessfulLogin(now);
        String rawToken = SessionTokens.newToken();
        UserSession session = sessions.save(new UserSession(user, SessionTokens.hash(rawToken), now,
                now.plus(properties.sessionAbsoluteTimeout()), client.ipAddress(), client.userAgent()));

        audit.record(AuditEvent.of(AuditActions.LOGIN, AuditOutcome.SUCCESS)
                .actor(user.getId(), user.getUsername())
                .entity("USER_SESSION", session.getId())
                .ip(client.ipAddress()));

        CurrentUserResponse currentUser = new CurrentUserResponse(user.getId(), user.getUsername(),
                user.getDisplayName(), users.findRoleCodes(user.getId()), users.findPermissionCodes(user.getId()),
                user.isMustChangePassword());
        return new LoginResponse(rawToken, session.getExpiresAt(), currentUser);
    }

    @Transactional
    public void logout(AuthenticatedUser principal, ClientInfo client) {
        sessions.findById(principal.sessionId()).ifPresent(session -> {
            session.revoke(clock.instant(), UserSession.REVOKED_LOGOUT);
            audit.record(AuditEvent.of(AuditActions.LOGOUT, AuditOutcome.SUCCESS)
                    .actor(principal.userId(), principal.username())
                    .entity("USER_SESSION", session.getId())
                    .ip(client.ipAddress()));
        });
    }

    /** Changes the password and signs the user out everywhere except the current session. */
    @Transactional
    public void changePassword(AuthenticatedUser principal, String currentPassword, String newPassword,
                               ClientInfo client) {
        UserAccount user = users.findById(principal.userId())
                .orElseThrow(() -> new NotFoundException("User"));
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BusinessRuleException("CURRENT_PASSWORD_INCORRECT", "The current password is incorrect.");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new BusinessRuleException("PASSWORD_REUSED", "The new password must differ from the current one.");
        }
        passwordPolicy.enforce(newPassword, user.getUsername());

        Instant now = clock.instant();
        user.changePassword(passwordEncoder.encode(newPassword), now);
        int revoked = sessions.revokeOtherSessions(user.getId(), principal.sessionId(), now,
                UserSession.REVOKED_PASSWORD_CHANGED);

        audit.record(AuditEvent.of(AuditActions.PASSWORD_CHANGED, AuditOutcome.SUCCESS)
                .actor(user.getId(), user.getUsername())
                .entity("USER", user.getId())
                .details(Map.of("otherSessionsRevoked", revoked))
                .ip(client.ipAddress()));
    }

    private void auditLoginFailure(UUID userId, String username, String reason, ClientInfo client) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("reason", reason);
        audit.record(AuditEvent.of(AuditActions.LOGIN, AuditOutcome.FAILURE)
                .actor(userId, username)
                .details(details)
                .ip(client.ipAddress()));
    }
}
