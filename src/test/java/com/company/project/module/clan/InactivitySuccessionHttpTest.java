package com.company.project.module.clan;

import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.clan.entity.SuccessionPlan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.InactivitySuccessionRepository;
import com.company.project.module.clan.repository.SuccessionPlanRepository;
import com.company.project.module.clan.service.InactivitySuccessionService;
import com.company.project.module.user.entity.User;
import java.time.Instant;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.inactivity-succession.enabled=false",
                "spring.datasource.url=jdbc:h2:mem:inactivity_http;DB_CLOSE_DELAY=-1;MODE=PostgreSQL"})
@AutoConfigureMockMvc
class InactivitySuccessionHttpTest extends GenealogyTestFixture {
    @Autowired InactivitySuccessionRepository policies;
    @Autowired SuccessionPlanRepository plans;
    @Autowired InactivitySuccessionService service;
    @Autowired TestRestTemplate http;
    @Autowired PasswordEncoder passwords;
    @LocalServerPort int port;

    @Test
    @EnabledIfSystemProperty(named = "inactivity.browser", matches = "true")
    void realBrowserConfiguresConsentsChecksInAndWithdraws() throws Exception {
        var owner = newUser();
        var target = newUser();
        String password = "Inactivity-" + UUID.randomUUID() + "!7";
        for (var user : new User[] {owner, target}) {
            user.setEmailVerified(true);
            user.setPasswordHash(passwords.encode(password));
            users.saveAndFlush(user);
        }
        var clan = newClan(owner);
        newTree(clan);
        membership(owner, clan, MembershipStatus.ACTIVE);
        membership(target, clan, MembershipStatus.ACTIVE);
        var plan = new SuccessionPlan();
        plan.setClanId(clan.getId());
        plan.setScopeKey("CLAN_OWNER");
        plan.setHolderUserId(owner.getId());
        plan.setPrimaryUserId(target.getId());
        plan.setRevision(1);
        plan.setPrimaryAcceptedRevision(1L);
        plans.saveAndFlush(plan);
        Path frontend = Path.of(System.getProperty("inactivity.fe-root")).toAbsolutePath();
        Path script = frontend.resolve("tests/support/inactivity-live.mjs");
        assertThat(Files.isRegularFile(script)).isTrue();
        Path artifacts = Path.of("target", "inactivity-live").toAbsolutePath();
        Files.createDirectories(artifacts);
        var input = Map.of("ownerEmail", owner.getEmail(), "candidateEmail", target.getEmail(),
                "password", password, "backend", "http://127.0.0.1:" + port,
                "artifacts", artifacts.toString());
        Process process = new ProcessBuilder("node", script.toString()).directory(frontend.toFile())
                .redirectErrorStream(true).redirectOutput(artifacts.resolve("browser.log").toFile()).start();
        try {
            process.getOutputStream().write(json.writeValueAsBytes(input));
            process.getOutputStream().close();
            assertThat(process.waitFor(150, TimeUnit.SECONDS)).as("Browser deadline").isTrue();
            assertThat(process.exitValue()).as(Files.readString(artifacts.resolve("browser.log"))).isZero();
        } finally {
            if (process.isAlive()) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
        }
        var row = policies.findById(clan.getId()).orElseThrow();
        assertThat(row.getStatus()).isEqualTo("DISABLED");
        assertThat(row.getInactiveDays()).isEqualTo(45);
        assertThat(row.getGraceDays()).isEqualTo(5);
        assertThat(row.getAcceptedAt()).isNull();
        assertThat(users.findById(owner.getId()).orElseThrow().getLastInteractiveAt()).isNotNull();
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwner().getId()).isEqualTo(owner.getId());
    }

    private ResponseEntity<String> request(User actor, HttpMethod method, String path, Object body) {
        var headers = new HttpHeaders();
        headers.set("Authorization", bearer(actor));
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    @Test
    void liveHttpPersistsConsentWarnsAndCheckInCancelsTransfer() throws Exception {
        var owner = newUser();
        var target = newUser();
        target.setEmailVerified(true);
        users.saveAndFlush(target);
        var clan = newClan(owner);
        membership(owner, clan, MembershipStatus.ACTIVE);
        membership(target, clan, MembershipStatus.ACTIVE);
        var plan = new SuccessionPlan();
        plan.setClanId(clan.getId());
        plan.setScopeKey("CLAN_OWNER");
        plan.setHolderUserId(owner.getId());
        plan.setPrimaryUserId(target.getId());
        plan.setRevision(1);
        plan.setPrimaryAcceptedRevision(1L);
        plans.saveAndFlush(plan);
        String path = "/api/v1/clans/" + clan.getId() + "/inactivity-succession";
        var input = Map.of("inactiveDays", 30, "graceDays", 5, "expectedVersion", 0);
        assertThat(request(target, HttpMethod.PUT, path, input).getStatusCode().value()).isEqualTo(403);
        assertThat(request(owner, HttpMethod.PUT, path, input).getStatusCode().value()).isEqualTo(200);
        var row = policies.findById(clan.getId()).orElseThrow();
        assertThat(request(target, HttpMethod.POST, path + "/consent",
                Map.of("expectedVersion", row.getVersion(), "accept", true)).getStatusCode().value()).isEqualTo(200);
        row = policies.findById(clan.getId()).orElseThrow();
        row.setLastActivityAt(Instant.now().minusSeconds(31L * 86400));
        policies.saveAndFlush(row);
        service.evaluate(clan.getId());
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("WAITING");
        var response = request(owner, HttpMethod.POST, path + "/check-in", null);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(json.readTree(response.getBody()).path("data").path("status").asText()).isEqualTo("ACTIVE");
        assertThat(policies.findById(clan.getId()).orElseThrow().getTransferAfter()).isNull();
    }

    @Test
    void passwordLoginCountsButRefreshDoesNotCountAsInteractiveActivity() throws Exception {
        var user = newUser();
        user.setEmailVerified(true);
        user.setPasswordHash(passwords.encode("Fixture-Password-123!"));
        users.saveAndFlush(user);
        var response = http.postForEntity("/api/v1/auth/login",
                Map.of("email", user.getEmail(), "password", "Fixture-Password-123!"), String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        var tokens = json.readTree(response.getBody()).path("data");
        Instant last = users.findById(user.getId()).orElseThrow().getLastInteractiveAt();
        assertThat(last).isNotNull();
        var refreshed = http.postForEntity("/api/v1/auth/refresh",
                Map.of("refreshToken", tokens.path("refreshToken").asText()), String.class);
        assertThat(refreshed.getStatusCode().value()).isEqualTo(200);
        assertThat(users.findById(user.getId()).orElseThrow().getLastInteractiveAt()).isEqualTo(last);
    }
}
