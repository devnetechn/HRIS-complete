package com.company.hris.security.application;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;

import com.company.hris.common.error.BusinessRuleException;

/**
 * Length-first policy in line with NIST SP 800-63B: long passphrases are encouraged, with a
 * minimal character-mix rule kept because HR staff commonly expect one.
 */
@Component
public class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;

    public List<String> violations(String password, String username) {
        List<String> problems = new ArrayList<>();
        if (password == null || password.length() < MIN_LENGTH) {
            problems.add("Password must be at least " + MIN_LENGTH + " characters long.");
            return problems;
        }
        if (password.length() > MAX_LENGTH) {
            problems.add("Password must be at most " + MAX_LENGTH + " characters long.");
        }
        if (password.chars().noneMatch(Character::isLetter) || password.chars().noneMatch(Character::isDigit)) {
            problems.add("Password must contain at least one letter and one digit.");
        }
        if (password.chars().distinct().count() < 5) {
            problems.add("Password must not consist of a few repeated characters.");
        }
        if (username != null && password.toLowerCase(Locale.ROOT).contains(username.toLowerCase(Locale.ROOT))) {
            problems.add("Password must not contain the username.");
        }
        return problems;
    }

    public void enforce(String password, String username) {
        List<String> problems = violations(password, username);
        if (!problems.isEmpty()) {
            throw new BusinessRuleException("PASSWORD_POLICY", String.join(" ", problems));
        }
    }
}
