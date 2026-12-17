package com.company.hris.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.company.hris.security.domain.UserAccount;
import com.company.hris.security.domain.UserSession;

class UserAccountLockoutTest {

    private final Instant now = Instant.parse("2026-12-16T01:00:00Z");

    @Test
    void locksOnMaxAttemptsAndUnlocksAfterDuration() {
        UserAccount user = new UserAccount("jdelacruz", "Juan", "hash");
        for (int i = 0; i < 4; i++) {
            assertThat(user.registerFailedLogin(now, 5, Duration.ofMinutes(15))).isFalse();
        }
        assertThat(user.registerFailedLogin(now, 5, Duration.ofMinutes(15))).isTrue();
        assertThat(user.isLocked(now.plus(Duration.ofMinutes(14)))).isTrue();
        assertThat(user.isLocked(now.plus(Duration.ofMinutes(15)))).isFalse();
    }

    @Test
    void sessionIdleAndAbsoluteExpiry() {
        UserSession session = new UserSession(new UserAccount("a.user", "A", "h"), "x".repeat(64), now,
                now.plus(Duration.ofHours(12)), null, null);
        assertThat(session.isIdle(now.plus(Duration.ofMinutes(30)), Duration.ofMinutes(30))).isFalse();
        assertThat(session.isIdle(now.plus(Duration.ofMinutes(31)), Duration.ofMinutes(30))).isTrue();
        assertThat(session.isExpired(now.plus(Duration.ofHours(12)))).isTrue();

        session.touch(now.plusSeconds(30));
        assertThat(session.getLastSeenAt()).isEqualTo(now);
        session.touch(now.plusSeconds(90));
        assertThat(session.getLastSeenAt()).isEqualTo(now.plusSeconds(90));
    }

    @Test
    void revokeKeepsFirstReason() {
        UserSession session = new UserSession(new UserAccount("a.user", "A", "h"), "x".repeat(64), now,
                now.plus(Duration.ofHours(1)), null, null);
        session.revoke(now, UserSession.REVOKED_LOGOUT);
        session.revoke(now.plusSeconds(5), UserSession.REVOKED_EXPIRED);
        assertThat(session.getRevokedReason()).isEqualTo(UserSession.REVOKED_LOGOUT);
    }
}
