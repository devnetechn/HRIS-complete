package com.company.hris.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.company.hris.common.error.BusinessRuleException;
import com.company.hris.security.application.PasswordPolicy;

class PasswordPolicyTest {

    private final PasswordPolicy policy = new PasswordPolicy();

    @Test
    void acceptsLongPassphraseWithLetterAndDigit() {
        assertThat(policy.violations("payroll season 2026 is here", "jdelacruz")).isEmpty();
    }

    @Test
    void rejectsShortPasswords() {
        assertThat(policy.violations("Abc12345678", "user")).hasSize(1);
    }

    @Test
    void rejectsPasswordsWithoutDigitsOrLetters() {
        assertThat(policy.violations("onlylettershere", "user")).isNotEmpty();
        assertThat(policy.violations("123456789012", "user")).isNotEmpty();
    }

    @Test
    void rejectsRepeatedCharactersAndUsername() {
        assertThat(policy.violations("aaaa1111aaaa1111", "user")).isNotEmpty();
        assertThat(policy.violations("JDelaCruz-2026-x", "jdelacruz")).isNotEmpty();
    }

    @Test
    void rejectsOverlongPasswords() {
        assertThat(policy.violations("a1".repeat(65), "user")).isNotEmpty();
    }

    @Test
    void enforceThrowsBusinessRuleException() {
        assertThatThrownBy(() -> policy.enforce("short1", "user"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("at least 12");
    }
}
