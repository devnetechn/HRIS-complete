package com.company.hris.support;

import org.flywaydb.core.Flyway;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IntegrationTest.Config.class)
public abstract class IntegrationTest {

    public static final String BOOTSTRAP_ADMIN = "bootstrap.admin";
    public static final String BOOTSTRAP_PASSWORD = "Initial-Setup-Phrase-2026";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
        registry.add("hris.security.bootstrap.admin-username", () -> BOOTSTRAP_ADMIN);
        registry.add("hris.security.bootstrap.admin-password", () -> BOOTSTRAP_PASSWORD);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Config {

        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }

        /** Gives every test run a freshly migrated schema on the local test database. */
        @Bean
        FlywayMigrationStrategy cleanMigrateOnLocalDatabase() {
            return (Flyway flyway) -> {
                if (TestDatabase.usesLocalDatabase()) {
                    flyway.clean();
                }
                flyway.migrate();
            };
        }

        @Bean
        TestUsers testUsers(com.company.hris.security.infrastructure.UserAccountRepository users,
                            com.company.hris.security.infrastructure.RoleRepository roles,
                            org.springframework.security.crypto.password.PasswordEncoder encoder,
                            org.springframework.transaction.support.TransactionTemplate transactions) {
            return new TestUsers(users, roles, encoder, transactions);
        }
    }
}
