package com.company.hris.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.company.hris.security.application.SessionTokens;

class SessionTokensTest {

    @Test
    void tokensAreWellFormedAndUnique() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            String token = SessionTokens.newToken();
            assertThat(SessionTokens.isWellFormed(token)).isTrue();
            assertThat(seen.add(token)).isTrue();
        }
    }

    @Test
    void hashIsStableHexSha256() {
        String token = SessionTokens.newToken();
        assertThat(SessionTokens.hash(token)).hasSize(64).matches("[0-9a-f]+").isEqualTo(SessionTokens.hash(token));
    }

    @Test
    void rejectsMalformedTokens() {
        assertThat(SessionTokens.isWellFormed(null)).isFalse();
        assertThat(SessionTokens.isWellFormed("short")).isFalse();
        assertThat(SessionTokens.isWellFormed("!".repeat(43))).isFalse();
    }
}
