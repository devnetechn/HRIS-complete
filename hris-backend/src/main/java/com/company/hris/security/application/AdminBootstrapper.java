package com.company.hris.security.application;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.company.hris.audit.application.AuditActions;
import com.company.hris.audit.application.AuditEvent;
import com.company.hris.audit.application.AuditService;
import com.company.hris.audit.domain.AuditOutcome;
import com.company.hris.security.config.SecurityProperties;
import com.company.hris.security.domain.Role;
import com.company.hris.security.domain.UserAccount;
import com.company.hris.security.infrastructure.RoleRepository;
import com.company.hris.security.infrastructure.UserAccountRepository;

/**
 * Creates the first administrator from environment variables when no user exists. There is no
 * default password: without configuration the server starts with no accounts and says so.
 */
@Component
public class AdminBootstrapper implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapper.class);

    private final UserAccountRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AuditService audit;
    private final SecurityProperties properties;

    public AdminBootstrapper(UserAccountRepository users, RoleRepository roles, PasswordEncoder passwordEncoder,
                             PasswordPolicy passwordPolicy, AuditService audit, SecurityProperties properties) {
        this.users = users;
        this.roles = roles;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.audit = audit;
        this.properties = properties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            return;
        }
        SecurityProperties.Bootstrap bootstrap = properties.bootstrap();
        if (!bootstrap.isConfigured()) {
            log.warn("No user accounts exist. Set HRIS_BOOTSTRAP_ADMIN_USERNAME and HRIS_BOOTSTRAP_ADMIN_PASSWORD "
                    + "and restart to create the first administrator.");
            return;
        }
        String username = AuthenticationService.normalizeUsername(bootstrap.adminUsername());
        List<String> problems = passwordPolicy.violations(bootstrap.adminPassword(), username);
        if (!problems.isEmpty()) {
            throw new IllegalStateException("HRIS_BOOTSTRAP_ADMIN_PASSWORD was rejected: " + String.join(" ", problems)
                    + " Choose a different password and start the server again.");
        }
        Role admin = roles.findByCode(Role.ADMIN)
                .orElseThrow(() -> new IllegalStateException("ADMIN role missing; migrations incomplete"));

        UserAccount account = new UserAccount(username, "System Administrator",
                passwordEncoder.encode(bootstrap.adminPassword()));
        account.assignRole(admin);
        users.save(account);

        audit.record(AuditEvent.of(AuditActions.ADMIN_BOOTSTRAPPED, AuditOutcome.SUCCESS)
                .entity("USER", account.getId())
                .details(Map.of("username", username)));
        log.info("Created bootstrap administrator '{}'. The password must be changed at first login; "
                + "remove the HRIS_BOOTSTRAP_ADMIN_* variables now.", username);
    }
}
