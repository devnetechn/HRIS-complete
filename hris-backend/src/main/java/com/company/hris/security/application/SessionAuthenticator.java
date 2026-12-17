package com.company.hris.security.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.security.config.SecurityProperties;
import com.company.hris.security.domain.UserAccount;
import com.company.hris.security.domain.UserSession;
import com.company.hris.security.infrastructure.UserAccountRepository;
import com.company.hris.security.infrastructure.UserSessionRepository;

/** Resolves a bearer token to a principal, enforcing absolute expiry, idle timeout and revocation. */
@Service
public class SessionAuthenticator {

    private final UserSessionRepository sessions;
    private final UserAccountRepository users;
    private final SecurityProperties properties;
    private final Clock clock;

    public SessionAuthenticator(UserSessionRepository sessions, UserAccountRepository users,
                                SecurityProperties properties, Clock clock) {
        this.sessions = sessions;
        this.users = users;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public Optional<AuthenticatedUser> authenticate(String rawToken) {
        if (!SessionTokens.isWellFormed(rawToken)) {
            return Optional.empty();
        }
        Optional<UserSession> found = sessions.findByTokenHash(SessionTokens.hash(rawToken));
        if (found.isEmpty() || found.get().isRevoked()) {
            return Optional.empty();
        }
        UserSession session = found.get();
        Instant now = clock.instant();
        if (session.isExpired(now)) {
            session.revoke(now, UserSession.REVOKED_EXPIRED);
            return Optional.empty();
        }
        if (session.isIdle(now, properties.sessionIdleTimeout())) {
            session.revoke(now, UserSession.REVOKED_IDLE);
            return Optional.empty();
        }
        UserAccount user = session.getUser();
        if (!user.isActive()) {
            session.revoke(now, UserSession.REVOKED_USER_DISABLED);
            return Optional.empty();
        }
        session.touch(now);
        return Optional.of(new AuthenticatedUser(user.getId(), user.getUsername(), user.getDisplayName(),
                session.getId(), users.findRoleCodes(user.getId()), users.findPermissionCodes(user.getId()),
                user.isMustChangePassword()));
    }
}
