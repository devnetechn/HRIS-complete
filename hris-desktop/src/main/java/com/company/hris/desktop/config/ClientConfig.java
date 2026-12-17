package com.company.hris.desktop.config;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;

/**
 * Client settings, resolved in order: JVM system property, environment variable, the user's
 * {@code %APPDATA%\HRIS\client.properties}, then the machine-wide
 * {@code %PROGRAMDATA%\HRIS\client.properties} that IT writes once per workstation. Nothing secret
 * is stored here.
 */
public record ClientConfig(URI serverUri, Optional<Path> truststorePath, char[] truststorePassword) {

    private static final String DEFAULT_SERVER = "http://localhost:8080";

    public static ClientConfig load() {
        Properties file = layered(configDirectory(), machineConfigDirectory());
        String server = resolve("hris.server.url", "HRIS_SERVER_URL", file).orElse(DEFAULT_SERVER);
        Optional<Path> truststore = resolve("hris.client.truststore.path", "HRIS_CLIENT_TRUSTSTORE_PATH", file)
                .filter(value -> !value.isBlank())
                .map(Path::of);
        char[] password = resolve("hris.client.truststore.password", "HRIS_CLIENT_TRUSTSTORE_PASSWORD", file)
                .map(String::toCharArray)
                .orElse(new char[0]);
        return new ClientConfig(normalize(server), truststore, password);
    }

    static URI normalize(String server) {
        String trimmed = server.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        URI uri = URI.create(trimmed);
        if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException("Server URL must start with http:// or https://");
        }
        return uri;
    }

    public boolean isSecure() {
        return "https".equalsIgnoreCase(serverUri.getScheme());
    }

    public static Path configDirectory() {
        String appData = System.getenv("APPDATA");
        Path base = appData != null ? Path.of(appData) : Path.of(System.getProperty("user.home"));
        return base.resolve("HRIS");
    }

    /** The folder of the machine-wide settings file, shared by every user of the workstation. */
    public static Path machineConfigDirectory() {
        String programData = System.getenv("PROGRAMDATA");
        Path base = programData != null ? Path.of(programData) : configDirectory().getParent();
        return base.resolve("HRIS");
    }

    private static Optional<String> resolve(String property, String env, Properties file) {
        String value = System.getProperty(property);
        if (value == null) {
            value = System.getenv(env);
        }
        if (value == null) {
            value = file.getProperty(property);
        }
        return Optional.ofNullable(value);
    }

    /** The user's settings, falling back to the machine-wide settings for any key the user's file lacks. */
    static Properties layered(Path userDirectory, Path machineDirectory) {
        Properties settings = new Properties(readConfigFile(machineDirectory));
        settings.putAll(readConfigFile(userDirectory));
        return settings;
    }

    static Properties readConfigFile(Path directory) {
        Properties properties = new Properties();
        Path file = directory.resolve("client.properties");
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                properties.load(in);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read " + file, e);
            }
        }
        return properties;
    }
}
