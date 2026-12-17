package com.company.hris.desktop.api;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.function.Supplier;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.company.hris.contracts.common.ProblemResponse;
import com.company.hris.desktop.config.ClientConfig;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Blocking JSON client for the HRIS API. Call it from a background thread (see FxAsync), never
 * from the JavaFX application thread.
 */
public class ApiClient {

    private static final Logger log = LoggerFactory.getLogger(ApiClient.class);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

    private final URI baseUri;
    private final HttpClient http;
    private final JsonMapper json;
    private final Supplier<String> tokenSupplier;
    private volatile Runnable unauthenticatedHandler = () -> { };

    public ApiClient(ClientConfig config, Supplier<String> tokenSupplier) {
        this(config.serverUri(), buildHttpClient(config), tokenSupplier);
    }

    ApiClient(URI baseUri, HttpClient http, Supplier<String> tokenSupplier) {
        this.baseUri = baseUri;
        this.http = http;
        this.tokenSupplier = tokenSupplier;
        this.json = JsonMapper.builder()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();
    }

    /** Invoked (on the calling thread) whenever an authenticated call is rejected with 401. */
    public void onUnauthenticated(Runnable handler) {
        this.unauthenticatedHandler = handler;
    }

    public <T> T get(String path, Map<String, ?> query, Class<T> type) {
        return send(request(path, query).GET(), body -> json.readValue(body, type));
    }

    public <T> T get(String path, Map<String, ?> query, TypeReference<T> type) {
        return send(request(path, query).GET(), body -> json.readValue(body, type));
    }

    public <T> T post(String path, Object payload, Class<T> type) {
        return send(request(path, Map.of())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))),
                body -> json.readValue(body, type));
    }

    public void post(String path, Object payload) {
        HttpRequest.BodyPublisher publisher = payload == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload));
        send(request(path, Map.of()).header("Content-Type", "application/json").POST(publisher), body -> null);
    }

    public <T> T put(String path, Object payload, Class<T> type) {
        return send(request(path, Map.of())
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))),
                body -> json.readValue(body, type));
    }

    public void delete(String path) {
        send(request(path, Map.of()).DELETE(), body -> null);
    }

    /** Uploads one file as multipart/form-data together with plain form fields. */
    public <T> T upload(String path, Map<String, String> fields, String fileField, Path file, Class<T> type) {
        String boundary = "----hris" + UUID.randomUUID().toString().replace("-", "");
        List<byte[]> parts = new ArrayList<>();
        fields.forEach((name, value) -> parts.add(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n"
                + "Content-Type: text/plain; charset=UTF-8\r\n\r\n" + value + "\r\n")
                .getBytes(StandardCharsets.UTF_8)));
        String fileName = file.getFileName().toString().replace("\"", "_").replace("\r", "").replace("\n", "");
        parts.add(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + fileField + "\"; filename=\"" + fileName + "\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        try {
            parts.add(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new ApiException("Cannot read " + fileName + ".", e);
        }
        parts.add(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return send(request(path, Map.of())
                .timeout(Duration.ofMinutes(5))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArrays(parts)),
                body -> json.readValue(body, type));
    }

    /** Downloads a binary response body. */
    public byte[] download(String path) {
        return download(path, Map.of());
    }

    /** Downloads a binary response body; reports can take a while to build. */
    public byte[] download(String path, Map<String, ?> query) {
        return sendForBytes(request(path, query).timeout(Duration.ofMinutes(5)).GET());
    }

    private HttpRequest.Builder request(String path, Map<String, ?> query) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(resolve(path, query))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json, application/problem+json")
                .header("X-Correlation-Id", UUID.randomUUID().toString());
        String token = tokenSupplier.get();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder;
    }

    URI resolve(String path, Map<String, ?> query) {
        StringJoiner params = new StringJoiner("&");
        new LinkedHashMap<>(query).forEach((key, value) -> {
            if (value != null && !value.toString().isBlank()) {
                params.add(URLEncoder.encode(key, StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(value.toString(), StandardCharsets.UTF_8));
            }
        });
        String suffix = params.length() == 0 ? "" : "?" + params;
        return URI.create(baseUri + path + suffix);
    }

    private <T> T send(HttpRequest.Builder builder, BodyReader<T> reader) {
        byte[] bytes = sendForBytes(builder);
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            return reader.read(new String(bytes, StandardCharsets.UTF_8));
        } catch (JacksonException e) {
            throw new ApiException("The server returned an unexpected response.", e);
        }
    }

    private byte[] sendForBytes(HttpRequest.Builder builder) {
        HttpRequest request = builder.build();
        HttpResponse<byte[]> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            log.warn("Request {} {} failed: {}", request.method(), request.uri().getPath(), e.toString());
            throw new ApiException("Cannot reach the HRIS server. Check the network connection.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException("The request was interrupted.", e);
        }

        int status = response.statusCode();
        if (status >= 200 && status < 300) {
            return status == 204 ? null : response.body();
        }

        ProblemResponse problem = parseProblem(new String(response.body(), StandardCharsets.UTF_8));
        if (status == 401 && request.headers().firstValue("Authorization").isPresent()) {
            unauthenticatedHandler.run();
        }
        throw new ApiException(status, problem, "The server rejected the request (HTTP " + status + ").");
    }

    private ProblemResponse parseProblem(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return json.readValue(body, ProblemResponse.class);
        } catch (JacksonException e) {
            return null;
        }
    }

    private static HttpClient buildHttpClient(ClientConfig config) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER);
        config.truststorePath().ifPresent(path -> builder.sslContext(sslContext(path, config.truststorePassword())));
        return builder.build();
    }

    private static SSLContext sslContext(java.nio.file.Path truststore, char[] password) {
        try (InputStream in = Files.newInputStream(truststore)) {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(in, password);
            TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            factory.init(store);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, factory.getTrustManagers(), null);
            return context;
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Cannot load truststore " + truststore, e);
        }
    }

    @FunctionalInterface
    private interface BodyReader<T> {
        T read(String body);
    }
}
