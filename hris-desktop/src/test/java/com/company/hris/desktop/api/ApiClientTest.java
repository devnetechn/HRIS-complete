package com.company.hris.desktop.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.company.hris.contracts.auth.LoginRequest;
import com.company.hris.contracts.auth.LoginResponse;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

class ApiClientTest {

    private HttpServer server;
    private URI baseUri;
    private final AtomicReference<String> lastAuthorization = new AtomicReference<>();
    private final AtomicReference<String> lastQuery = new AtomicReference<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/auth/login", exchange -> respond(exchange, 200, "application/json", """
                {"accessToken":"tok","expiresAt":"2026-12-16T12:00:00Z","unknownField":1,
                 "user":{"id":"0193a4d2-7f00-7000-8000-000000000001","username":"hr.user","displayName":"HR User",
                         "roles":["HR"],"permissions":[],"passwordChangeRequired":false}}
                """));
        server.createContext("/api/v1/auth/me", exchange -> {
            lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, 401, "application/problem+json", """
                    {"type":"urn:hris:problem:authentication-required","title":"Unauthorized","status":401,
                     "detail":"Sign in to continue.","code":"AUTHENTICATION_REQUIRED","correlationId":"c-1","errors":[]}
                    """);
        });
        server.createContext("/api/v1/echo", exchange -> {
            lastQuery.set(exchange.getRequestURI().getRawQuery());
            respond(exchange, 500, "text/plain", "boom");
        });
        server.start();
        baseUri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void parsesSuccessfulResponseAndIgnoresUnknownFields() {
        ApiClient client = new ApiClient(baseUri, HttpClient.newHttpClient(), () -> null);
        LoginResponse response = client.post("/api/v1/auth/login", new LoginRequest("hr.user", "x"), LoginResponse.class);
        assertThat(response.accessToken()).isEqualTo("tok");
        assertThat(response.user().roles()).containsExactly("HR");
        assertThat(response.expiresAt()).hasToString("2026-12-16T12:00:00Z");
    }

    @Test
    void sendsBearerTokenAndReportsProblemOn401() {
        AtomicBoolean unauthenticated = new AtomicBoolean();
        ApiClient client = new ApiClient(baseUri, HttpClient.newHttpClient(), () -> "secret-token");
        client.onUnauthenticated(() -> unauthenticated.set(true));

        assertThatThrownBy(() -> client.get("/api/v1/auth/me", Map.of(), Object.class))
                .isInstanceOfSatisfying(ApiException.class, error -> {
                    assertThat(error.status()).isEqualTo(401);
                    assertThat(error.code()).isEqualTo("AUTHENTICATION_REQUIRED");
                    assertThat(error.getMessage()).isEqualTo("Sign in to continue.");
                });
        assertThat(lastAuthorization.get()).isEqualTo("Bearer secret-token");
        assertThat(unauthenticated).isTrue();
    }

    @Test
    void nonJsonErrorBodyFallsBackToGenericMessageAndEncodesQuery() {
        ApiClient client = new ApiClient(baseUri, HttpClient.newHttpClient(), () -> null);
        assertThatThrownBy(() -> client.get("/api/v1/echo", Map.of("q", "Dela Cruz & Co"), Object.class))
                .isInstanceOfSatisfying(ApiException.class, error -> {
                    assertThat(error.status()).isEqualTo(500);
                    assertThat(error.problem()).isNull();
                });
        assertThat(lastQuery.get()).isEqualTo("q=Dela+Cruz+%26+Co");
    }

    @Test
    void unreachableServerIsReportedAsConnectionFailure() {
        server.stop(0);
        ApiClient client = new ApiClient(baseUri, HttpClient.newHttpClient(), () -> null);
        assertThatThrownBy(() -> client.get("/api/v1/auth/me", Map.of(), Object.class))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.isConnectionFailure()).isTrue());
    }

    private static void respond(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
