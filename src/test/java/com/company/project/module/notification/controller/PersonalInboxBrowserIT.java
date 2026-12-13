package com.company.project.module.notification.controller;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/** Opt-in browser uses real frontend, HTTP authentication and an isolated ephemeral H2 database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:personal_inbox_browser;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.h2.console.enabled=false", "server.address=127.0.0.1", "app.event-reminders.enabled=false"})
@AutoConfigureMockMvc
@EnabledIfSystemProperty(named = "inbox.browser", matches = "true")
class PersonalInboxBrowserIT extends GenealogyTestFixture {
    @Autowired TestRestTemplate http;
    @Autowired PasswordEncoder passwords;
    @LocalServerPort int port;

    @Test
    void nomineeAcceptsAndWithdrawsInsideInboxWithoutOpeningOwnerManagement() throws Exception {
        User owner = newUser(); owner.setEmailVerified(true); users.saveAndFlush(owner);
        User nominee = newUser(); nominee.setEmailVerified(true);
        String password = "Inbox-" + UUID.randomUUID() + "!7";
        nominee.setPasswordHash(passwords.encode(password)); users.saveAndFlush(nominee);
        var clan = newClan(owner); newTree(clan);
        membership(owner, clan, MembershipStatus.ACTIVE);
        membership(nominee, clan, MembershipStatus.ACTIVE);
        String designation = "/api/v1/clans/" + clan.getId() + "/succession/designation";
        HttpHeaders headers = new HttpHeaders(); headers.set("Authorization", bearer(owner));
        var configured = http.exchange(designation, HttpMethod.PUT,
                new HttpEntity<>(Map.of("expectedVersion", 0, "primaryUserId", nominee.getId()), headers), JsonNode.class);
        assertThat(configured.getStatusCode().value()).isEqualTo(200);
        Path frontend = Path.of(System.getProperty("inbox.fe-root")).toAbsolutePath();
        Path script = frontend.resolve("tests/support/personal-inbox-live.mjs");
        assertThat(Files.isRegularFile(script)).isTrue();
        Path artifacts = Path.of("target", "personal-inbox-live").toAbsolutePath(); Files.createDirectories(artifacts);
        var input = Map.of("email", nominee.getEmail(), "password", password,
                "backend", "http://127.0.0.1:" + port, "artifacts", artifacts.toString());
        Process process = new ProcessBuilder("node", script.toString()).directory(frontend.toFile())
                .redirectErrorStream(true).redirectOutput(artifacts.resolve("browser.log").toFile()).start();
        try {
            process.getOutputStream().write(json.writeValueAsBytes(input)); process.getOutputStream().close();
            assertThat(process.waitFor(150, TimeUnit.SECONDS)).as("Browser finishes within its deadline").isTrue();
            assertThat(process.exitValue()).as(Files.readString(artifacts.resolve("browser.log"), StandardCharsets.UTF_8)).isZero();
        } finally {
            if (process.isAlive()) { process.descendants().forEach(ProcessHandle::destroyForcibly); process.destroyForcibly(); }
        }
        headers.set("Authorization", bearer(nominee));
        var plan = http.exchange(designation, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class).getBody().path("data");
        assertThat(plan.path("primaryAccepted").asBoolean()).isFalse();
        assertThat(plan.path("version").asLong()).isEqualTo(configured.getBody().at("/data/version").asLong() + 2);
        var inbox = http.exchange("/api/v1/notifications/inbox", HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class).getBody().path("data");
        assertThat(inbox.path("unreadCount").asLong()).isZero();
        assertThat(inbox.at("/content/0/status").asText()).isEqualTo("READ");
        assertThat(Duration.between(Instant.parse(inbox.at("/content/0/createdAt").asText()), Instant.now()).abs())
                .isLessThan(Duration.ofMinutes(3));
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwner().getId()).isEqualTo(owner.getId());
    }
}
