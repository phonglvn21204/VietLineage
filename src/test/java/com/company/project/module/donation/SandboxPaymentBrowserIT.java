package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.company.project.module.clan.enums.MembershipStatus;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;

/** Opt-in real FE/HTTP/H2 journey; provider and email delivery remain test doubles. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
    "spring.datasource.url=jdbc:h2:mem:sandbox_browser;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.h2.console.enabled=false", "server.address=127.0.0.1"
})
@EnabledIfSystemProperty(named = "donation.sandbox.browser", matches = "true")
class SandboxPaymentBrowserIT extends SandboxPaymentIntegrationTest {
    @Autowired private TestRestTemplate http;
    @LocalServerPort private int port;

    @Test
    void realBrowserUsesNormalLoginAndWaitsForAuthenticatedIpn() throws Exception {
        Path frontend = Path.of(System.getProperty("donation.sandbox.fe-root")).toAbsolutePath();
        Path script = frontend.resolve("tests/support/donation-sandbox-live.mjs");
        assertThat(Files.isRegularFile(script)).isTrue();
        String email = "fe-sandbox-" + UUID.randomUUID() + "@example.test";
        String password = "Sandbox-" + UUID.randomUUID() + "!7";
        AtomicReference<String> otp = new AtomicReference<>();
        doAnswer(call -> { otp.set(call.getArgument(1)); return null; })
                .when(mail).sendEmailVerificationOtp(anyString(), anyString());
        try {
            assertThat(http.postForEntity("/api/v1/auth/register",
                    Map.of("email", email, "password", password, "fullName", "Sandbox donor"), JsonNode.class)
                    .getStatusCode().value()).isEqualTo(201);
            assertThat(otp.get()).isNotNull();
            assertThat(http.postForEntity("/api/v1/auth/verify-email", Map.of("email", email, "otp", otp.get()), JsonNode.class)
                    .getStatusCode().value()).isEqualTo(200);
            reader = users.findByEmail(email).orElseThrow();
            membership(reader, clan, MembershipStatus.ACTIVE);
            var d = ready();
            var intent = intentsFor(d.path("id").asLong());
            when(client.simulateSandboxCredit(anyString(), any(), anyString())).thenReturn("credit-synthetic");
            var payload = json.createObjectNode().put("email", email).put("password", password)
                    .put("backend", "http://127.0.0.1:" + port).put("donationId", d.path("id").asLong());
            payload.set("credit", credit(intent));
            var process = new ProcessBuilder("node.exe", script.toString()).directory(frontend.toFile())
                    .redirectErrorStream(true).redirectOutput(Path.of("target/sandbox-payment-live-browser.log").toFile()).start();
            try (var input = process.getOutputStream()) {
                input.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!process.waitFor(100, TimeUnit.SECONDS)) { process.destroyForcibly(); throw new AssertionError("Live browser timed out"); }
            assertThat(process.exitValue()).as("Inspect target/sandbox-payment-live-browser.log").isZero();
            assertThat(current(d).path("confirmedAmount").asInt()).isEqualTo(100000);
            verify(client, times(1)).simulateSandboxCredit(anyString(), any(), anyString());
        } finally {
            // Registration mail was deliberately captured for this one test, never delivered.
            clearInvocations(mail);
        }
    }
}
