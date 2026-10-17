package com.company.project.module.familytree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;

import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.storage.service.StorageService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Tag("postgres-concurrency")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "spring.h2.console.enabled=false", "app.event-reminders.enabled=false"})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DuplicateReviewHttpPostgresTest {
    @Autowired DataSource source;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationContext context;
    @LocalServerPort int port;
    @MockBean MailService mail;
    @MockBean TwilioVerifyClient twilio;
    @MockBean GoongMapsService goong;
    @MockBean StorageService storage;
    @MockBean EvidenceFileStorage evidence;
    private final Map<String, String> otps = new HashMap<>();
    private Path output;
    private static Shared state;
    private static final List<Map<String, Object>> statuses = new ArrayList<>();

    private static final class Account {
        String email;
        String password;
        String token;
        long id;
    }

    private static final class Shared {
        Account a;
        Account b;
        long clan;
        long tree;
        long member;
        long candidate;
        long review;
        Object firstContext;
    }

    @DynamicPropertySource
    static void onlyOwned(DynamicPropertyRegistry ignored) {
        DuplicateReviewPostgresGuard.configuration();
    }

    @BeforeEach
    void setup() throws Exception {
        DuplicateReviewPostgresGuard.database(source);
        output = Files.createDirectory(Path.of(System.getenv("DONATION01F_OUTPUT"))
                .resolve("duplicate-review-http-" + UUID.randomUUID().toString().replace("-", "")));
        doAnswer(call -> {
            otps.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(mail).sendEmailVerificationOtp(anyString(), anyString());
    }

    @AfterEach
    void noRealProviderOperations() {
        verifyNoInteractions(twilio, goong, storage, evidence);
    }

    @AfterAll
    static void releaseRamCredentials() {
        state = null;
    }

    @Test
    @Order(1)
    void realCurlRegistrationVerificationLoginAndDurableDismiss() throws Exception {
        state = new Shared();
        state.a = account();
        state.b = account();
        assertTrue(state.a.id != state.b.id, "Distinct HTTP accounts required");
        assertEquals(state.a.id, call("GET", "/api/v1/users/me", state.a.token, null, 200).at("/data/id").asLong());
        assertEquals(state.b.id, call("GET", "/api/v1/users/me", state.b.token, null, 200).at("/data/id").asLong());
        state.clan = call("POST", "/api/v1/clans", state.a.token,
                Map.of("name", "Synthetic HTTP clan", "code", "DUP-" + UUID.randomUUID()), 201).at("/data/id").asLong();
        state.tree = call("POST", "/api/v1/family-trees", state.a.token,
                Map.of("clanId", state.clan, "name", "Synthetic HTTP tree"), 201).at("/data/id").asLong();
        var profile = Map.of("familyTreeId", state.tree, "fullName", "Synthetic repeated HTTP profile", "dateOfBirth", "1980-05-12");
        state.member = call("POST", "/api/v1/family-members", state.a.token, profile, 201).at("/data/id").asLong();
        state.candidate = call("POST", "/api/v1/family-members", state.a.token, profile, 201).at("/data/id").asLong();
        var denied = call("GET", base(), state.b.token, null, 404);
        privateError(denied);
        call("POST", "/api/v1/clans/" + state.clan + "/members", state.a.token, Map.of("userId", state.b.id), 201);
        privateError(call("GET", base(), state.b.token, null, 403));
        privateError(call("GET", base(), null, null, 401));
        privateError(call("GET", base(), "synthetic-invalid", null, 401));
        var preview = preview();
        assertTrue(preview.path("match").isObject(), "Expected corroborated candidate");
        assertTrue(preview.path("snapshotKey").asText().matches("[0-9a-f]{64}"), "Expected server binding");
        assertEquals(1, candidates().path("totalCandidates").asInt());
        var reviewed = call("POST", base(), state.a.token, command(preview, "DISMISS"), 201).path("data");
        state.review = reviewed.path("id").asLong();
        assertEquals("REJECTED", reviewed.path("status").asText());
        assertEquals("CURRENT", reviewed.path("currentness").asText());
        assertEquals(0, candidates().path("totalCandidates").asInt());
        assertEquals(1, call("GET", base() + "?status=REJECTED", state.a.token, null, 200).at("/data/totalElements").asInt());
        assertEquals(1L, jdbc.queryForObject("select count(*) from duplicate_suggestions where family_tree_id=?",
                Long.class, state.tree));
        state.firstContext = context;
    }

    @Test
    @Order(2)
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
    void ownedBackendRestartKeepsDecisionThenReopenConfirmStaleAndMergeUseRealHttp() throws Exception {
        assertNotNull(state, "The first HTTP phase must have completed");
        assertTrue(state.firstContext != context, "An actual new Spring Boot/Tomcat context is required");
        login(state.a);
        assertEquals(state.a.id, call("GET", "/api/v1/users/me", state.a.token, null, 200).at("/data/id").asLong());
        assertEquals(0, candidates().path("totalCandidates").asInt());
        var p = preview();
        assertEquals(state.review, p.at("/review/id").asLong());
        assertEquals("CURRENT", p.at("/review/currentness").asText());
        var reopened = call("POST", base(), state.a.token, command(p, "REOPEN"), 200).path("data");
        assertEquals("PENDING", reopened.path("status").asText());
        assertEquals(1L, reopened.path("version").asLong());
        assertEquals(1, candidates().path("totalCandidates").asInt());
        var confirmed = call("POST", base(), state.a.token, command(preview(), "CONFIRM"), 200).path("data");
        assertEquals("CONFIRMED", confirmed.path("status").asText());
        assertFalse(call("GET", "/api/v1/family-members/" + state.member, state.a.token, null, 200).at("/data/archived").asBoolean());
        p = preview();
        var old = command(p, "DISMISS");
        call("PATCH", "/api/v1/family-members/" + state.member, state.a.token,
                Map.of("expectedVersion", p.path("aVersion").asLong(), "gender", "FEMALE"), 200);
        assertEquals("VERSION_CONFLICT", call("POST", base(), state.a.token, old, 409).path("errorCode").asText());
        assertEquals("STALE_CONTEXT", preview().at("/review/currentness").asText());
        assertEquals(1, candidates().path("totalCandidates").asInt());
        var injected = command(preview(), "DISMISS");
        injected.put("reviewerId", state.b.id);
        privateError(call("POST", base(), state.a.token, injected, 400));
        privateError(call("POST", base(), state.b.token, command(preview(), "DISMISS"), 403));
        assertEquals("MEMBER_IN_USE", call("DELETE", "/api/v1/family-members/" + state.candidate,
                state.a.token, null, 409).path("errorCode").asText());
        var merge = call("GET", "/api/v1/family-trees/" + state.tree + "/merge-preview?sourceMemberId="
                + state.member + "&targetMemberId=" + state.candidate, state.a.token, null, 200).path("data");
        assertTrue(merge.path("conflicts").isEmpty(), "Expected an explicitly reviewable merge");
        call("POST", "/api/v1/family-trees/" + state.tree + "/merge", state.a.token,
                Map.of("sourceMemberId", state.member, "targetMemberId", state.candidate,
                        "expectedTreeVersion", merge.path("treeVersion").asLong(),
                        "expectedSourceVersion", merge.at("/source/version").asLong(),
                        "expectedTargetVersion", merge.at("/target/version").asLong()), 200);
        assertEquals(0, call("GET", base(), state.a.token, null, 200).at("/data/totalElements").asInt());
        assertEquals("CONFIRMED", jdbc.queryForObject("select status from duplicate_suggestions where id=?",
                String.class, state.review));
        assertEquals(state.member, jdbc.queryForObject("select source_member_id from duplicate_suggestions where id=?",
                Long.class, state.review));
        System.out.println("DUPLICATE_REVIEW_HTTP_REQUESTS=" + statuses.size() + "; FAILURES=0; OWNED_CONTEXT_RESTARTS=1");
    }

    private Account account() throws Exception {
        var a = new Account();
        a.email = "dupreview-" + UUID.randomUUID() + "@example.test";
        a.password = "ReviewTest9!" + UUID.randomUUID().toString().replace("-", "");
        a.id = call("POST", "/api/v1/auth/register", null,
                Map.of("email", a.email, "password", a.password, "fullName", "Synthetic HTTP user"), 201).at("/data/id").asLong();
        call("POST", "/api/v1/auth/login", null, Map.of("email", a.email, "password", a.password), 403);
        String otp = otps.remove(a.email);
        assertNotNull(otp, "Mock email OTP must be observed");
        call("POST", "/api/v1/auth/verify-email", null, Map.of("email", a.email, "otp", otp), 200);
        login(a);
        return a;
    }

    private void login(Account a) throws Exception {
        var data = call("POST", "/api/v1/auth/login", null, Map.of("email", a.email, "password", a.password), 200).path("data");
        assertEquals(a.id, data.at("/user/id").asLong(), "Login must return the same fake account");
        a.token = data.path("accessToken").asText();
        assertTrue(!a.token.isBlank(), "Access token required in RAM");
    }

    private String base() {
        return "/api/v1/family-trees/" + state.tree + "/duplicate-reviews";
    }

    private JsonNode preview() throws Exception {
        return call("GET", base() + "/preview?memberAId=" + state.member + "&memberBId=" + state.candidate,
                state.a.token, null, 200).path("data");
    }

    private JsonNode candidates() throws Exception {
        return call("GET", "/api/v1/family-trees/" + state.tree + "/members/" + state.member
                + "/duplicate-candidates", state.a.token, null, 200).path("data");
    }

    private Map<String, Object> command(JsonNode p, String action) {
        var body = new LinkedHashMap<String, Object>();
        body.put("memberAId", p.path("memberAId").asLong());
        body.put("memberBId", p.path("memberBId").asLong());
        body.put("action", action);
        body.put("expectedTreeVersion", p.path("treeVersion").asLong());
        body.put("expectedAVersion", p.path("aVersion").asLong());
        body.put("expectedBVersion", p.path("bVersion").asLong());
        body.put("expectedReviewVersion", p.path("review").isObject() ? p.at("/review/version").asLong() : -1);
        body.put("detectionMethod", p.path("detectionMethod").asText());
        body.put("snapshotKey", p.path("snapshotKey").asText());
        return body;
    }

    private void privateError(JsonNode error) {
        assertFalse(error.has("data"), "Errors must not contain a successful projection");
        String raw = error.toString();
        assertFalse(raw.contains("Synthetic repeated HTTP profile"), "No profile content in error");
        if (state != null) {
            for (Account a : new Account[]{state.a, state.b}) {
                if (a != null) {
                    assertFalse(raw.contains(a.email) || raw.contains(a.password)
                            || a.token != null && raw.contains(a.token), "No account values in error");
                }
            }
        }
    }

    private JsonNode call(String method, String route, String token, Object body, int expected) throws Exception {
        String id = UUID.randomUUID().toString().replace("-", "");
        Path request = output.resolve(id + "-request.json");
        Path response = output.resolve(id + "-response.json");
        Path headers = output.resolve(id + "-headers.txt");
        Path errors = output.resolve(id + "-stderr.txt");
        var args = new ArrayList<>(List.of("curl.exe", "--silent", "--show-error", "--connect-timeout", "5",
                "--max-time", "20", "--request", method, "--output", response.toString(),
                "--dump-header", headers.toString(), "--write-out", "%{http_code}", "--config", "-"));
        if (body != null) {
            Files.writeString(request, json.writeValueAsString(body), StandardCharsets.UTF_8);
            args.addAll(List.of("--header", "Content-Type: application/json", "--data-binary", "@" + request));
        }
        args.add("http://127.0.0.1:" + port + route);
        Process process = new ProcessBuilder(args).redirectError(errors.toFile()).start();
        try (var stdin = process.getOutputStream()) {
            if (token != null) {
                stdin.write(("header = \"Authorization: Bearer " + token + "\"\n").getBytes(StandardCharsets.UTF_8));
            }
        }
        boolean parsed = false;
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Owned curl must finish");
            assertEquals(0, process.exitValue(), "curl transport must succeed");
            int actual = Integer.parseInt(new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip());
            JsonNode value = json.readTree(Files.readAllBytes(response));
            parsed = true;
            statuses.add(Map.of("request", statuses.size() + 1, "expected", expected, "actual", actual,
                    "errorCode", value.path("errorCode").asText(), "jsonParsed", true));
            Files.writeString(output.resolve("http-statuses.json"), json.writeValueAsString(statuses), StandardCharsets.UTF_8);
            assertEquals(expected, actual, "Actual curl HTTP status");
            if (route.contains("/duplicate-reviews")) {
                assertTrue(Files.readString(headers).toLowerCase().contains("no-store"), "Review responses must be no-store");
            }
            if (expected >= 400) {
                privateError(value);
            }
            return value;
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor(10, TimeUnit.SECONDS);
            }
            if (parsed) {
                for (Path path : List.of(request, response, headers, errors)) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }
}

