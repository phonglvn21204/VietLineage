package com.company.project.module.website;

import com.company.project.module.website.support.LocalSharingArtifacts;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Test-only curl adapter; headers through stdin, UTF8 body file, status separate from response. */
final class LocalSharingCurl implements AutoCloseable {
    private final LocalSharingArtifacts artifacts = LocalSharingArtifacts.create(Instant.now());
    private final Path request = artifacts.write("request.json", new byte[0]);
    private final Path response = artifacts.write("response.json", new byte[0]);
    private final Path headers = artifacts.write("headers.txt", new byte[0]);
    private final ObjectMapper json;
    private final String origin;
    private Process process;
    int calls;

    LocalSharingCurl(ObjectMapper json, int port) throws Exception {
        assertThat(port).isPositive().isNotEqualTo(8080);
        this.json = json;
        origin = "http://127.0.0.1:" + port;
    }

    JsonNode call(String method, String path, String jwt, String grant, Object body, int expected, String... extraHeaders) throws Exception {
        return call(method, path, jwt, grant, body, expected, true, extraHeaders);
    }

    JsonNode call(String method, String path, String jwt, String grant, Object body, int expected, boolean jsonResponse, String... extraHeaders) throws Exception {
        var command = new ArrayList<>(List.of("curl.exe", "-sS", "--noproxy", "*", "--connect-timeout", "5", "--max-time", "20",
                "-X", method, "-o", response.toString(), "-D", headers.toString(), "-w", "%{http_code}", "--config", "-"));
        if (body != null) {
            Files.writeString(request, body instanceof String raw ? raw : json.writeValueAsString(body), StandardCharsets.UTF_8);
            command.addAll(List.of("-H", "Content-Type: application/json", "--data-binary", "@" + request));
        }
        command.add(origin + path);
        process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            try (var input = process.getOutputStream()) {
                var config = new StringBuilder();
                if (jwt != null) {
                    assertThat(jwt.matches("[A-Za-z0-9._-]+")).isTrue();
                    config.append("header = \"Authorization: Bearer ").append(jwt).append("\"\n");
                }
                if (grant != null) {
                    assertThat(grant.matches("[A-Za-z0-9_-]{43}")).isTrue();
                    config.append("header = \"X-Website-Access-Token: ").append(grant).append("\"\n");
                }
                for (String header : extraHeaders) {
                    assertThat(header.contains("\n") || header.contains("\r") || header.contains("\"")).isFalse();
                    config.append("header = \"").append(header).append("\"\n");
                }
                input.write(config.toString().getBytes(StandardCharsets.UTF_8));
            }
            assertThat(process.waitFor(25, TimeUnit.SECONDS)).as("Owned curl timeout").isTrue();
            assertThat(process.exitValue()).as("Owned curl exit").isZero();
            int actual = Integer.parseInt(new String(process.getInputStream().readNBytes(4), StandardCharsets.US_ASCII).trim());
            assertThat(actual).as("HTTP status (response suppressed)").isEqualTo(expected);
            calls++;
            String raw = Files.readString(response, StandardCharsets.UTF_8);
            if (!jsonResponse) {
                assertThat(raw).doesNotContain("Reviewed HTTP local text", "Reviewed HTTP article");
                return json.nullNode();
            }
            JsonNode parsed = json.readTree(raw);
            assertThat(parsed.isObject()).isTrue();
            boolean legacyCreated = expected == 201 && (path.equals("/api/v1/clans") || path.matches("/api/v1/clans/[0-9]+/members"));
            assertThat(parsed.path("status").asInt()).as("HTTP envelope (response suppressed)").isEqualTo(legacyCreated ? 200 : expected);
            if (expected >= 400) {
                assertThat(parsed.has("data")).isFalse();
                assertThat(raw).doesNotContain("password", "email", "phone", "Reviewed HTTP", "tokenDigest", "codeDigest");
            }
            if (path.contains("/website") || path.contains("/clan-websites/")) {
                String h = Files.readString(headers, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                assertThat(h).contains("cache-control: no-store", "referrer-policy: no-referrer");
            }
            return parsed;
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                assertThat(process.waitFor(5, TimeUnit.SECONDS)).isTrue();
            }
            process = null;
        }
    }

    @Override
    public void close() throws Exception {
        artifacts.dispose(() -> process == null || !process.isAlive());
        assertThat(Files.exists(artifacts.root())).isFalse();
    }
}
