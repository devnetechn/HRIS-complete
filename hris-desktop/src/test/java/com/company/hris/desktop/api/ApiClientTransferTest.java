package com.company.hris.desktop.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

class ApiClientTransferTest {

    record Echo(String method, String body) {
    }

    private HttpServer server;
    private ApiClient client;
    private final AtomicReference<String> contentType = new AtomicReference<>();
    private final AtomicReference<byte[]> received = new AtomicReference<>();
    private final AtomicReference<String> method = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/record", exchange -> {
            method.set(exchange.getRequestMethod());
            contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            received.set(exchange.getRequestBody().readAllBytes());
            if (exchange.getRequestMethod().equals("DELETE")) {
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
            } else {
                String json = "{\"method\":\"" + exchange.getRequestMethod() + "\",\"body\":\"ok\"}";
                respond(exchange, 200, json.getBytes(StandardCharsets.UTF_8));
            }
        });
        server.createContext("/file", exchange -> respond(exchange, 200, new byte[] {0, (byte) 0xFF, 10, 13, 0x25}));
        server.start();
        client = new ApiClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                HttpClient.newHttpClient(), () -> "t");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void putSendsJsonAndDeleteAcceptsNoContent() {
        Echo echo = client.put("/record", Map.of("name", "Operations"), Echo.class);
        assertThat(echo.method()).isEqualTo("PUT");
        assertThat(new String(received.get(), StandardCharsets.UTF_8)).isEqualTo("{\"name\":\"Operations\"}");

        client.delete("/record");
        assertThat(method.get()).isEqualTo("DELETE");
    }

    @Test
    void uploadSendsMultipartWithFieldsAndExactFileBytes(@TempDir Path dir) throws IOException {
        byte[] content = new byte[] {'%', 'P', 'D', 'F', 0, (byte) 0xFF, '\r', '\n', '-', '-'};
        Path file = Files.write(dir.resolve("contract 2026.pdf"), content);

        client.upload("/record", Map.of("documentType", "CONTRACT", "title", "Kontrata ñ"), "file", file, Echo.class);

        String type = contentType.get();
        assertThat(type).startsWith("multipart/form-data; boundary=");
        String boundary = type.substring(type.indexOf('=') + 1);
        byte[] body = received.get();
        String text = new String(body, StandardCharsets.ISO_8859_1);
        assertThat(text).startsWith("--" + boundary + "\r\n").endsWith("\r\n--" + boundary + "--\r\n");
        assertThat(new String(body, StandardCharsets.UTF_8))
                .contains("name=\"documentType\"\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\nCONTRACT\r\n")
                .contains("\r\n\r\nKontrata ñ\r\n")
                .contains("name=\"file\"; filename=\"contract 2026.pdf\"");

        String fileHeaderEnd = "Content-Type: application/octet-stream\r\n\r\n";
        int start = text.indexOf(fileHeaderEnd) + fileHeaderEnd.length();
        int end = text.lastIndexOf("\r\n--" + boundary + "--");
        byte[] sent = java.util.Arrays.copyOfRange(body, start, end);
        assertThat(sent).isEqualTo(content);
    }

    @Test
    void downloadReturnsBinaryBodyUnchanged() {
        assertThat(client.download("/file")).containsExactly(0, (byte) 0xFF, 10, 13, 0x25);
    }

    private static void respond(HttpExchange exchange, int status, byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
