package com.company.hris.support;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import com.company.hris.security.domain.UserAccount;
import com.company.hris.security.infrastructure.RoleRepository;
import com.company.hris.security.infrastructure.UserAccountRepository;

/** Creates uniquely named accounts so tests never depend on each other's state. */
public class TestUsers {

    public static final String PASSWORD = "Correct-Horse-Battery-42";
    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private final UserAccountRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final TransactionTemplate transactions;

    TestUsers(UserAccountRepository users, RoleRepository roles, PasswordEncoder encoder,
              TransactionTemplate transactions) {
        this.users = users;
        this.roles = roles;
        this.encoder = encoder;
        this.transactions = transactions;
    }

    /** An active account with the given role whose password is {@link #PASSWORD}. */
    public String create(String roleCode) {
        return create(roleCode, false);
    }

    public String create(String roleCode, boolean mustChangePassword) {
        String username = "user" + SEQUENCE.incrementAndGet() + "." + UUID.randomUUID().toString().substring(0, 8);
        transactions.executeWithoutResult(status -> {
            UserAccount account = new UserAccount(username, "Test " + username, encoder.encode(PASSWORD));
            if (!mustChangePassword) {
                account.changePassword(encoder.encode(PASSWORD), Instant.now());
            }
            account.assignRole(roles.findByCode(roleCode).orElseThrow());
            users.save(account);
        });
        return username;
    }
}
