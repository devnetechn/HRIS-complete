package com.company.hris.support;

import java.net.URI;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Chooses the database for integration tests:
 * <ul>
 *   <li>HRIS_TEST_DB_URL set: a dedicated local database whose name must end in "_test".
 *       It is wiped (Flyway clean) at context start.</li>
 *   <li>Otherwise: a throwaway PostgreSQL container via Testcontainers (requires Docker).</li>
 * </ul>
 */
public final class TestDatabase {

    private static PostgreSQLContainer container;

    private TestDatabase() {
    }

    public static boolean usesLocalDatabase() {
        String url = System.getenv("HRIS_TEST_DB_URL");
        return url != null && !url.isBlank();
    }

    public static synchronized void register(DynamicPropertyRegistry registry) {
        if (usesLocalDatabase()) {
            String url = System.getenv("HRIS_TEST_DB_URL");
            requireTestDatabaseName(url);
            registry.add("spring.datasource.url", () -> url);
            registry.add("spring.datasource.username", () -> System.getenv("HRIS_TEST_DB_USERNAME"));
            registry.add("spring.datasource.password", () -> System.getenv("HRIS_TEST_DB_PASSWORD"));
            registry.add("spring.flyway.clean-disabled", () -> "false");
            return;
        }
        if (container == null) {
            container = new PostgreSQLContainer("postgres:18-alpine");
            container.start();
        }
        registry.add("spring.datasource.url", container::getJdbcUrl);
        registry.add("spring.datasource.username", container::getUsername);
        registry.add("spring.datasource.password", container::getPassword);
    }

    static void requireTestDatabaseName(String jdbcUrl) {
        String path = URI.create(jdbcUrl.substring("jdbc:".length())).getPath();
        String databaseName = path == null ? "" : path.replaceFirst("^/", "");
        if (!databaseName.endsWith("_test")) {
            throw new IllegalStateException("Refusing to run destructive tests against database '" + databaseName
                    + "'. HRIS_TEST_DB_URL must name a database ending in _test.");
        }
    }
}
