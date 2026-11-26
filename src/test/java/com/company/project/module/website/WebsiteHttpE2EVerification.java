package com.company.project.module.website;

import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.website.support.WebsiteSecrets;
import com.company.project.module.website.support.WebsiteSharingClock;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Called only by the guarded standalone runner; secrets never enter its reports. */
public final class WebsiteHttpE2EVerification {
    private static final String PRIVATE_TEXT = "SYNTHETIC-WEBSITE-PRIVATE";
    private static final String REVIEWED_TEXT = "Synthetic reviewed article";
    private final ConfigurableApplicationContext context;
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    private final Path output;
    private final String origin;
    private final List<Snapshot> snapshots = new ArrayList<>();
    private final List<String> results = new ArrayList<>();
    private final Set<String> routes = new HashSet<>();
    private String phase = "WEB-HTTP";
    private int requests;
    private int guestWindowCalls;

    public WebsiteHttpE2EVerification(ConfigurableApplicationContext context) throws Exception {
        require("true".equals(System.getenv("WEBSITE_HTTP_E2E")), "Website opt-in required");
        this.context = context;
        json = context.getBean(ObjectMapper.class);
        jdbc = context.getBean(JdbcTemplate.class);
        output = Path.of(System.getenv("DONATION01F_OUTPUT"));
        String url = context.getEnvironment().getProperty("spring.datasource.url");
        require(url != null && url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_(http|restore)"),
                "Dedicated Website database required");
        try (var connection = context.getBean(DataSource.class).getConnection()) {
            require("PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())
                    && url.equals(connection.getMetaData().getURL()), "Effective Website database mismatch");
            require(jdbc.queryForObject("select current_setting('server_version_num')::integer", Integer.class) >= 160000
                    && jdbc.queryForObject("select current_setting('server_version_num')::integer", Integer.class) < 170000,
                    "PostgreSQL 16 required");
            require(Path.of(jdbc.queryForObject("select current_setting('data_directory')", String.class)).toRealPath()
                    .equals(output.resolve("pgdata").toRealPath()), "Existing cluster prohibited");
        }
        int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        require(port != 8080, "Existing backend prohibited");
        origin = "http://127.0.0.1:" + port;
    }

    public State run() throws Exception {
        Map<String, String> mailbox = new ConcurrentHashMap<>();
        doAnswer(call -> {
            mailbox.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(context.getBean(MailService.class)).sendEmailVerificationOtp(anyString(), anyString());
        Account owner = account("OWNER", mailbox);
        Account member = account("MEMBER", mailbox);
        Account other = account("OTHER", mailbox);
        require(owner.id != member.id && owner.id != other.id && member.id != other.id, "Distinct principals required");
        long privateClan = clan(owner);
        long protectedClan = clan(owner);
        long publicClan = clan(other);
        create(owner, "/api/v1/clans/" + privateClan + "/members", Map.of("userId", member.id));
        create(owner, "/api/v1/clans/" + protectedClan + "/members", Map.of("userId", member.id));
        String privateWeb = web(privateClan);
        String protectedWeb = web(protectedClan);
        String publicWeb = web(publicClan);
        String privateSlug = slug();
        String protectedSlug = slug();
        String publicSlug = slug();

        check("no-jwt-management", null, null, "GET", privateWeb, null, 401, this::denied);
        check("invalid-jwt-management", new Account(0, "invalid.jwt"), null, "GET", privateWeb, null, 401, this::denied);
        check("member-cannot-create", member, null, "POST", privateWeb, website(privateSlug), 403, this::denied);
        JsonNode w = create(owner, privateWeb, website(privateSlug));
        require("PRIVATE".equals(w.path("visibility").asText()) && !w.path("isPublished").asBoolean(), "Unsafe website defaults");
        check("duplicate-site", owner, null, "POST", privateWeb, website(slug()), 409, this::denied);
        check("owner-site-detail", owner, null, "GET", privateWeb, null, 200, data -> version(data, 0));
        check("member-management-denied", member, null, "GET", privateWeb, null, 403, this::denied);
        check("draft-content-hidden", member, null, "GET", privateWeb + "/content", null, 404, this::denied);
        check("unknown-field-atomic", owner, null, "PATCH", privateWeb, Map.of("version", 0, "ownerId", member.id), 400, this::denied);
        check("duplicate-json", owner, null, "PATCH", privateWeb, "{\"version\":0,\"version\":1,\"title\":\"Synthetic\"}", 400, this::denied);
        check("required-null", owner, null, "PATCH", privateWeb, "{\"version\":0,\"title\":null}", 400, this::denied);
        w = check("site-patch", owner, null, "PATCH", privateWeb, Map.of("version", 0, "title", PRIVATE_TEXT), 200, data -> version(data, 1));
        check("stale-site-patch", owner, null, "PATCH", privateWeb, Map.of("version", 0, "title", "Stale"), 409, this::denied);
        check("publish-needs-attestation", owner, null, "POST", privateWeb + "/publish", Map.of("version", 1, "acknowledgeAudienceDisclosure", false), 400, this::denied);
        w = publish(owner, privateWeb, w);
        check("published-site-not-editable", owner, null, "PATCH", privateWeb, Map.of("version", w.path("version").asLong(), "title", "Changed"), 409, this::denied);
        remember("private-member-content", member, null, privateWeb + "/content", 200, data -> siteProjection(data, privateSlug));
        remember("private-guest-hidden", null, null, guest(privateSlug), 404, this::denied);

        check("forged-author", owner, null, "POST", privateWeb + "/posts", Map.of("slug", "same-post", "title", "Synthetic", "content", PRIVATE_TEXT, "authorId", member.id), 400, this::denied);
        JsonNode p = create(owner, privateWeb + "/posts", article("same-post", PRIVATE_TEXT));
        String pp = privateWeb + "/posts/" + id(p);
        check("owner-post-detail", owner, null, "GET", pp, null, 200, data -> version(data, 0));
        check("duplicate-post", owner, null, "POST", privateWeb + "/posts", article("same-post", PRIVATE_TEXT), 409, this::denied);
        check("owner-post-list", owner, null, "GET", privateWeb + "/posts", null, 200, data -> page(data, 1));
        check("draft-post-hidden", member, null, "GET", privateWeb + "/content/posts/same-post", null, 404, this::denied);
        p = check("post-patch", owner, null, "PATCH", pp, Map.of("version", 0, "title", "Synthetic edited"), 200, data -> version(data, 1));
        p = publish(owner, pp, p);
        check("published-post-not-editable", owner, null, "PATCH", pp, Map.of("version", p.path("version").asLong(), "title", "Changed"), 409, this::denied);
        remember("private-post-list", member, null, privateWeb + "/content/posts?size=1", 200, data -> contentPage(data, 1));
        remember("private-post-detail", member, null, privateWeb + "/content/posts/same-post", 200, data -> postProjection(data, PRIVATE_TEXT));
        p = check("hide-post", owner, null, "POST", pp + "/hide", command(p, false), 200, data -> require("HIDDEN".equals(data.path("status").asText()), "Hide mismatch"));
        check("hidden-post-count", member, null, "GET", privateWeb + "/content/posts", null, 200, data -> contentPage(data, 0));
        p = publish(owner, pp, p);
        JsonNode deleted = create(owner, privateWeb + "/posts", article("retained-deleted", PRIVATE_TEXT));
        check("soft-delete-draft", owner, null, "DELETE", privateWeb + "/posts/" + id(deleted) + "?version=0", null, 204, data -> require(data.isMissingNode(), "204 has data"));
        check("repeat-delete", owner, null, "DELETE", privateWeb + "/posts/" + id(deleted) + "?version=1", null, 404, this::denied);
        check("deleted-slug-not-reclaimed", owner, null, "POST", privateWeb + "/posts", article("retained-deleted", PRIVATE_TEXT), 409, this::denied);
        check("cross-clan-post-detail", owner, null, "GET", protectedWeb + "/posts/" + id(p), null, 404, this::denied);

        JsonNode publicSite = create(other, publicWeb, website(publicSlug));
        publicSite = audience(other, publicWeb, publicSite, "PUBLIC");
        JsonNode publicPost = create(other, publicWeb + "/posts", article("same-post", REVIEWED_TEXT));
        publicPost = publish(other, publicWeb + "/posts/" + id(publicPost), publicPost);
        publicSite = publish(other, publicWeb, publicSite);
        remember("public-site", null, null, guest(publicSlug), 200, data -> siteProjection(data, publicSlug));
        remember("public-post-list", null, null, guest(publicSlug) + "/posts?size=1", 200, data -> contentPage(data, 1));
        remember("public-cross-scope-detail", null, null, guest(publicSlug) + "/posts/same-post", 200, data -> {
            postProjection(data, REVIEWED_TEXT);
            require(!data.toString().contains(PRIVATE_TEXT), "Cross-scope private text exposed");
        });
        check("invalid-supplied-jwt-not-anonymous", new Account(0, "invalid.jwt"), null, "GET", guest(publicSlug), null, 401, this::denied);
        check("bad-pagination", null, null, "GET", guest(publicSlug) + "/posts?page=-1", null, 400, this::denied);
        check("unknown-public-write-not-permitted", null, null, "POST", guest(publicSlug) + "/posts", article("illegal", REVIEWED_TEXT), 401, this::denied);

        JsonNode protectedSite = create(owner, protectedWeb, website(protectedSlug));
        protectedSite = audience(owner, protectedWeb, protectedSite, "PROTECTED");
        JsonNode protectedPost = create(owner, protectedWeb + "/posts", article("same-post", REVIEWED_TEXT));
        protectedPost = publish(owner, protectedWeb + "/posts/" + id(protectedPost), protectedPost);
        protectedSite = publish(owner, protectedWeb, protectedSite);
        check("protected-missing-grant", null, null, "GET", guest(protectedSlug), null, 404, this::denied);
        check("member-code-create-denied", member, null, "POST", protectedWeb + "/access-codes", Map.of("maxUses", 1), 403, this::denied);
        JsonNode c = create(owner, protectedWeb + "/access-codes", Map.of("maxUses", 1));
        long codeId = c.at("/metadata/id").asLong();
        String code = c.path("code").asText();
        digestOnly(codeId, code);
        check("code-list-secret-free", owner, null, "GET", protectedWeb + "/access-codes", null, 200, data -> {
            page(data, 1);
            require(!data.toString().contains(code) && !data.toString().contains("Digest"), "Code metadata exposed secret");
        });
        check("wrong-code", null, null, "POST", guest(protectedSlug) + "/access", Map.of("code", WebsiteSecrets.generate()), 404, this::denied);
        require(number("select used_count from access_codes where id=?", codeId) == 0, "Failed exchange consumed use");
        JsonNode g = check("exchange-code", null, null, "POST", guest(protectedSlug) + "/access", Map.of("code", code), 200, data -> require(data.path("accessToken").asText().matches("[A-Za-z0-9_-]{43}"), "Grant missing"));
        String token = g.path("accessToken").asText();
        require(number("select count(*) from website_access_grants where token_digest=?", WebsiteSecrets.digest(token)) == 1, "Grant not persisted");
        remember("protected-site-grant", null, token, guest(protectedSlug), 200, data -> siteProjection(data, protectedSlug));
        remember("protected-post-list-grant", null, token, guest(protectedSlug) + "/posts", 200, data -> contentPage(data, 1));
        remember("protected-post-detail-grant", null, token, guest(protectedSlug) + "/posts/same-post", 200, data -> postProjection(data, REVIEWED_TEXT));
        require(number("select used_count from access_codes where id=?", codeId) == 1, "Reads consumed code uses");
        check("exhausted-code", null, null, "POST", guest(protectedSlug) + "/access", Map.of("code", code), 404, this::denied);
        check("wrong-grant", null, WebsiteSecrets.generate(), "GET", guest(protectedSlug), null, 404, this::denied);
        check("grant-query-not-accepted", null, null, "GET", guest(protectedSlug) + "?accessToken=placeholder", null, 400, this::denied);
        for (String privatePath : List.of(privateWeb, "/api/v1/users/me", "/api/v1/family-trees", "/api/v1/donations/me", "/api/v1/clans/" + privateClan + "/events")) {
            check("grant-is-not-jwt", null, token, "GET", privatePath, null, 401, this::denied);
        }
        check("auth01-cross-user-still-forbidden", member, token, "GET", "/api/v1/users/" + owner.id, null, 403, this::denied);
        check("auth01-user-list-still-forbidden", member, token, "GET", "/api/v1/users", null, 403, this::denied);

        // Use a new limiter window; expiry remains deterministic without sleeps or DB edits.
        testClock().value = testClock().now().plusSeconds(61);
        publicSite = check("unpublish-public", other, null, "POST", publicWeb + "/unpublish", command(publicSite, false), 200, data -> require(!data.path("isPublished").asBoolean(), "Unpublish mismatch"));
        check("unpublished-public-hidden", null, null, "GET", guest(publicSlug), null, 404, this::denied);
        publicSite = audience(other, publicWeb, publicSite, "PROTECTED");
        publicSite = publish(other, publicWeb, publicSite);
        check("wrong-website-grant", null, token, "GET", guest(publicSlug), null, 404, this::denied);
        check("wrong-website-code", null, null, "POST", guest(publicSlug) + "/access", Map.of("code", code), 404, this::denied);
        publicPost = check("audience-change-hides-post", other, null, "GET", publicWeb + "/posts/" + id(publicPost), null, 200, data -> require("HIDDEN".equals(data.path("status").asText()), "Old approval survived audience change"));
        publicPost = publish(other, publicWeb + "/posts/" + id(publicPost), publicPost);
        JsonNode otherCode = create(other, publicWeb + "/access-codes", Map.of("maxUses", 3));
        String otherToken = exchange(publicSlug, otherCode);
        check("protected-cross-scope-count", null, otherToken, "GET", guest(publicSlug) + "/posts", null, 200, data -> contentPage(data, 1));
        check("revoke-code", owner, null, "POST", protectedWeb + "/access-codes/" + codeId + "/revoke", Map.of("version", 1), 200, data -> require(data.path("isActive").isBoolean() && !data.path("isActive").asBoolean(), "Revoke mismatch"));
        remember("revoked-grant-hidden", null, token, guest(protectedSlug), 404, this::denied);
        remember("revoked-code-stays-hidden", null, token, guest(protectedSlug) + "/posts", 404, this::denied);

        JsonNode liveCode = create(owner, protectedWeb + "/access-codes", Map.of("maxUses", 4));
        String liveToken = exchange(protectedSlug, liveCode);
        remember("live-restorable-grant", null, liveToken, guest(protectedSlug), 200, data -> siteProjection(data, protectedSlug));
        testClock().value = testClock().now().plusSeconds(61);
        guestWindowCalls = 0;
        JsonNode shortCode = create(owner, protectedWeb + "/access-codes", Map.of("maxUses", 1,
                "expiresAt", testClock().now().plusSeconds(60).toString()));
        String shortToken = exchange(protectedSlug, shortCode);
        Instant expiry = testClock().now().plusSeconds(60);
        testClock().value = expiry.minusNanos(1000);
        check("grant-before-expiry", null, shortToken, "GET", guest(protectedSlug), null, 200, data -> siteProjection(data, protectedSlug));
        testClock().value = expiry;
        check("grant-at-expiry-denied", null, shortToken, "GET", guest(protectedSlug), null, 404, this::denied);
        check("old-expired-or-revoked-grant", null, token, "GET", guest(protectedSlug), null, 404, this::denied);
        long retainedPublicClan = clan(other);
        String retainedPublicWeb = web(retainedPublicClan);
        String retainedPublicSlug = slug();
        JsonNode retainedPublicSite = create(other, retainedPublicWeb, website(retainedPublicSlug));
        retainedPublicSite = audience(other, retainedPublicWeb, retainedPublicSite, "PUBLIC");
        publish(other, retainedPublicWeb, retainedPublicSite);
        remember("retained-public-site", null, null, guest(retainedPublicSlug), 200, data -> siteProjection(data, retainedPublicSlug));
        testClock().value = testClock().now().plusSeconds(61);
        guestWindowCalls = 0;
        List<Snapshot> finalSnapshots = new ArrayList<>();
        for (Snapshot snapshot : snapshots) {
            boolean invalidated = snapshot.label.startsWith("public-") || snapshot.label.endsWith("-grant") && snapshot.token != null && snapshot.token.equals(token);
            int status = invalidated ? 404 : snapshot.status;
            JsonNode data = check("capture-" + snapshot.label, snapshot.account, snapshot.token, "GET", snapshot.path, null, status,
                    result -> {
                        if (status >= 400) {
                            denied(result);
                        } else {
                            require(result.isObject(), "Restore capture missing projection");
                        }
                    });
            finalSnapshots.add(new Snapshot(snapshot.label, snapshot.account, snapshot.token, snapshot.path, status,
                    status >= 400 ? null : data.deepCopy()));
        }
        snapshots.clear();
        snapshots.addAll(finalSnapshots);
        require(number("select count(*) from clan_websites") == 4 && number("select count(*) from posts where status='DELETED'") == 1
                && number("select count(*) from website_access_grants") >= 3, "Backup Website fixture incomplete");
        require(routes.size() == 22, "Website route coverage incomplete");
        providers();
        writeResults();
        return new State(List.copyOf(snapshots), testClock().now(), owner, other, protectedWeb,
                guest(protectedSlug), guest(retainedPublicSlug), liveCode.at("/metadata/id").asLong(), liveToken, privateWeb, member,
                results.size(), requests);
    }

    public void restoreReads(State state) throws Exception {
        phase = "WEB-RESTORE";
        testClock().value = state.now;
        for (Snapshot snapshot : state.snapshots) {
            check(snapshot.label, snapshot.account, snapshot.token, "GET", snapshot.path, null, snapshot.status,
                    data -> {
                        if (snapshot.status >= 400) {
                            denied(data);
                        } else {
                            require(data.equals(snapshot.data), "Restored Website projection differs");
                        }
                    });
        }
        require(number("select count(*) from access_codes where trusted_issuance and code is not null") == 0, "Restored plaintext code found");
        providers();
        writeResults();
    }

    public void defaultPolicy(State state) throws Exception {
        phase = "WEB-DEFAULT";
        check("public-policy-not-approved", null, null, "GET", state.otherGuest, null, 503, this::denied);
        check("valid-grant-policy-not-approved", null, state.liveToken, "GET", state.protectedGuest, null, 503, this::denied);
        check("exchange-policy-not-approved", null, null, "POST", state.protectedGuest + "/access", Map.of("code", WebsiteSecrets.generate()), 503, this::denied);
        check("private-member-read-unaffected", state.member, null, "GET", state.privateWeb + "/content", null, 200, data -> require(data.has("slug"), "Private reader broken"));
        JsonNode code = check("default-policy-stop-allowed", state.owner, null, "POST", state.protectedWeb + "/access-codes/" + state.liveCodeId + "/revoke", Map.of("version", 1), 200, data -> require(data.path("isActive").isBoolean() && !data.path("isActive").asBoolean(), "Stop blocked"));
        require(code.path("version").asLong() == 2, "Restored revocation version mismatch");
        providers();
        writeResults();
    }

    public void summary(State state, WebsiteHttpE2EVerification restored, WebsiteHttpE2EVerification defaults) throws Exception {
        Map<String, Object> totals = Map.of("httpCases", state.cases, "httpRequests", state.requests, "routesCovered", routes.size(),
                "restoreHttpCases", restored.results.size(), "defaultPolicyCases", defaults.results.size(), "failures", 0, "blocked", 0);
        Files.writeString(output.resolve("website-summary.json"), json.writeValueAsString(totals), StandardCharsets.UTF_8);
        System.out.println("WEBSITE HTTP SUMMARY " + json.writeValueAsString(totals));
    }

    private void remember(String label, Account caller, String token, String path, int status, Consumer<JsonNode> assertion) throws Exception {
        JsonNode data = check(label, caller, token, "GET", path, null, status, assertion);
        snapshots.add(new Snapshot(label, caller, token, path, status, status >= 400 ? null : data.deepCopy()));
    }

    private Account account(String label, Map<String, String> mailbox) throws Exception {
        String email = "website-http-" + UUID.randomUUID() + "@example.test";
        String password = "Test-" + UUID.randomUUID() + "-Aa1!";
        JsonNode user = create(null, "/api/v1/auth/register", Map.of("email", email, "password", password, "fullName", "Synthetic " + label));
        check("unverified-login-" + label, null, null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 403, this::denied);
        String otp = mailbox.remove(email);
        require(otp != null, "Mock verification code missing");
        raw(null, null, "POST", "/api/v1/auth/verify-email", Map.of("email", email, "otp", otp), 200);
        JsonNode login = raw(null, null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 200).path("data");
        require(id(login.path("user")) == id(user), "Login identity mismatch");
        Account account = new Account(id(user), login.path("accessToken").asText());
        require(id(raw(account, null, "GET", "/api/v1/users/me", null, 200).path("data")) == account.id, "JWT principal mismatch");
        System.out.println("WEBSITE LOGIN " + label + ": HTTP 200; verified distinct test principal");
        return account;
    }

    private long clan(Account owner) throws Exception {
        return id(create(owner, "/api/v1/clans", Map.of("name", "Synthetic website clan", "code", "WH-" + UUID.randomUUID())));
    }

    private JsonNode create(Account caller, String path, Object body) throws Exception {
        return check("create", caller, null, "POST", path, body, 201, data -> require(data.isObject(), "Create missing data"));
    }

    private JsonNode publish(Account caller, String path, JsonNode data) throws Exception {
        return check("publish", caller, null, "POST", path + "/publish", command(data, true), 200, result -> version(result, data.path("version").asLong() + 1));
    }

    private JsonNode audience(Account caller, String path, JsonNode data, String visibility) throws Exception {
        return check("audience", caller, null, "PATCH", path, Map.of("version", data.path("version").asLong(), "visibility", visibility), 200,
                result -> require(visibility.equals(result.path("visibility").asText()), "Audience mismatch"));
    }

    private String exchange(String slug, JsonNode code) throws Exception {
        return check("exchange", null, null, "POST", guest(slug) + "/access", Map.of("code", code.path("code").asText()), 200,
                data -> require(data.path("accessToken").asText().matches("[A-Za-z0-9_-]{43}"), "Grant missing")).path("accessToken").asText();
    }

    private JsonNode check(String label, Account caller, String token, String method, String path, Object body, int status, Consumer<JsonNode> assertion) throws Exception {
        try {
            JsonNode response = raw(caller, token, method, path, body, status);
            JsonNode data = status >= 400 ? response : response.path("data");
            assertion.accept(data);
            String row = phase + "-" + (results.size() + 1) + " | " + label + " | expected=" + status + " actual=" + status + " | data=PASS | PASS";
            results.add(row);
            System.out.println(row);
            route(method, path);
            return data;
        } catch (Exception | AssertionError failure) {
            System.err.println(phase + " case=" + label + " | FAIL; private diagnostics suppressed");
            throw failure;
        }
    }

    private JsonNode raw(Account caller, String token, String method, String path, Object body, int expected) throws Exception {
        Path directory = Files.createTempDirectory(output, "website-curl-");
        Path response = directory.resolve("response.json");
        Path request = directory.resolve("request.json");
        Path headers = directory.resolve("headers.txt");
        Process curl = null;
        try {
            if (path.startsWith("/api/v1/public/clan-websites/") && context.getBean(WebsiteSharingClock.class) instanceof TestClock clock) {
                if (guestWindowCalls >= 20) {
                    clock.value = clock.now().plusSeconds(61);
                    guestWindowCalls = 0;
                }
                guestWindowCalls++;
            }
            List<String> command = new ArrayList<>(List.of("curl.exe", "-sS", "--noproxy", "*", "--connect-timeout", "5", "--max-time", "20",
                    "-X", method, "-o", response.toString(), "-D", headers.toString(), "-w", "%{http_code}", "--config", "-"));
            if (body != null) {
                Files.writeString(request, body instanceof String text ? text : json.writeValueAsString(body), StandardCharsets.UTF_8);
                command.addAll(List.of("-H", "Content-Type: application/json", "--data-binary", "@" + request));
            }
            command.add(origin + path);
            curl = new ProcessBuilder(command).start();
            try (var input = curl.getOutputStream()) {
                if (caller != null) {
                    input.write(("header = \"Authorization: Bearer " + caller.token + "\"\n").getBytes(StandardCharsets.UTF_8));
                }
                if (token != null) {
                    require(token.matches("[A-Za-z0-9_-]{43}"), "Unsafe grant header");
                    input.write(("header = \"X-Website-Access-Token: " + token + "\"\n").getBytes(StandardCharsets.UTF_8));
                }
            }
            require(curl.waitFor(25, TimeUnit.SECONDS) && curl.exitValue() == 0, "curl transport failure");
            int actual = Integer.parseInt(new String(curl.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            requests++;
            String raw = Files.readString(response, StandardCharsets.UTF_8);
            JsonNode parsed = raw.isEmpty() ? json.createObjectNode() : json.readTree(raw);
            require(parsed.isObject(), "JSON object required");
            if (actual != expected) {
                String code = parsed.path("errorCode").asText("NONE");
                System.err.println("WEBSITE HTTP mismatch expected=" + expected + " actual=" + actual + " errorCode="
                        + (code.matches("[A-Z_]{1,80}") ? code : "REDACTED"));
            }
            require(actual == expected, "Unexpected Website HTTP status");
            if (path.contains("/website") || path.contains("/clan-websites/")) {
                String h = Files.readString(headers, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                require(h.contains("cache-control: no-store") && h.contains("referrer-policy: no-referrer"), "Privacy headers missing");
                require(actual == 204 ? raw.isEmpty() : parsed.path("status").asInt() == actual, "Website envelope mismatch");
            }
            return parsed;
        } finally {
            if (curl != null && curl.isAlive()) {
                curl.destroyForcibly();
                require(curl.waitFor(5, TimeUnit.SECONDS), "Owned curl did not stop");
            }
            Files.deleteIfExists(request);
            Files.deleteIfExists(response);
            Files.deleteIfExists(headers);
            Files.deleteIfExists(directory);
        }
    }

    private void digestOnly(long codeId, String secret) {
        require(secret.matches("[A-Za-z0-9_-]{43}"), "Invalid generated code");
        require(number("select count(*) from access_codes where id=? and code is null and code_digest=? and trusted_issuance", codeId,
                WebsiteSecrets.digest(secret)) == 1, "Code not digest-only");
    }

    private void route(String method, String path) {
        String normalized = path.split("\\?", 2)[0].replaceAll("/clans/[0-9]+/website", "/clans/{clanId}/website")
                .replaceAll("/access-codes/[0-9]+", "/access-codes/{codeId}")
                .replaceAll("/posts/[0-9]+", "/posts/{postId}")
                .replaceAll("/content/posts/[a-z0-9-]+", "/content/posts/{postSlug}")
                .replaceAll("/public/clan-websites/[a-z0-9-]+", "/public/clan-websites/{websiteSlug}")
                .replaceAll("(\\{websiteSlug\\}/posts)/[a-z0-9-]+", "$1/{postSlug}");
        if ((normalized.contains("/website") || normalized.contains("/clan-websites/"))
                && !(method.equals("POST") && normalized.endsWith("{websiteSlug}/posts"))) {
            routes.add(method + " " + normalized);
        }
    }

    private void denied(JsonNode body) {
        String text = body.toString();
        require(!body.has("data") && !text.contains(PRIVATE_TEXT) && !text.contains(REVIEWED_TEXT) && !text.contains("email")
                && !text.contains("phone") && !text.contains("passwordHash") && !text.contains("accessToken") && !text.contains("Digest")
                && !text.contains("constraint") && !text.contains("synthetic.invalid"), "Denied response leaked private data");
    }

    private void siteProjection(JsonNode data, String slug) {
        require(slug.equals(data.path("slug").asText()), "Website scope mismatch");
        keys(data, Set.of("slug", "title", "description", "theme", "themeConfiguration"));
    }

    private void postProjection(JsonNode data, String content) {
        require(content.equals(data.path("content").asText()), "Post content mismatch");
        keys(data, Set.of("slug", "title", "content", "excerpt", "publishedAt"));
    }

    private void contentPage(JsonNode data, int total) {
        page(data, total);
        data.path("content").forEach(item -> keys(item, Set.of("slug", "title", "excerpt", "publishedAt")));
    }

    private void page(JsonNode data, int total) {
        require(data.path("content").isArray() && data.path("totalElements").asInt(-1) == total, "Page/count mismatch");
    }

    private void keys(JsonNode data, Set<String> allowed) {
        require(data.isObject(), "Projection must be an object");
        data.fieldNames().forEachRemaining(key -> require(allowed.contains(key), "Unexpected projection field"));
    }

    private void providers() {
        verifyNoInteractions(context.getBean(TwilioVerifyClient.class), context.getBean(GoongMapsService.class),
                context.getBean(StorageService.class), context.getBean(EvidenceFileStorage.class));
    }

    private void writeResults() throws Exception {
        Files.write(output.resolve(phase.toLowerCase(Locale.ROOT) + "-results.txt"), results, StandardCharsets.UTF_8);
        if (phase.equals("WEB-HTTP")) {
            Files.write(output.resolve("website-route-coverage.txt"), routes.stream().sorted().toList(), StandardCharsets.UTF_8);
        }
    }

    private long number(String sql, Object... args) {
        Long result = jdbc.queryForObject(sql, Long.class, args);
        require(result != null, "Database count missing");
        return result;
    }

    private TestClock testClock() {
        return (TestClock) context.getBean(WebsiteSharingClock.class);
    }

    private static Map<String, Object> command(JsonNode data, boolean publish) {
        return publish ? Map.of("version", data.path("version").asLong(), "acknowledgeAudienceDisclosure", true)
                : Map.of("version", data.path("version").asLong());
    }

    private static Map<String, Object> website(String slug) {
        return Map.of("slug", slug, "title", "Synthetic website", "description", "Synthetic reviewed description");
    }

    private static Map<String, Object> article(String slug, String content) {
        return Map.of("slug", slug, "title", "Synthetic article", "content", content);
    }

    private static void version(JsonNode data, long version) {
        require(data.path("version").asLong(-1) == version, "Version mismatch");
    }

    private static long id(JsonNode data) {
        require(data.path("id").asLong() > 0, "Identifier missing");
        return data.path("id").asLong();
    }

    private static String web(long clan) {
        return "/api/v1/clans/" + clan + "/website";
    }

    private static String guest(String slug) {
        return "/api/v1/public/clan-websites/" + slug;
    }

    private static String slug() {
        return "synthetic-" + UUID.randomUUID();
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("Website verification: " + message);
        }
    }

    private record Account(long id, String token) {
        @Override
        public String toString() {
            return "Synthetic test account [REDACTED]";
        }
    }

    private record Snapshot(String label, Account account, String token, String path, int status, JsonNode data) {
    }

    public record State(List<Snapshot> snapshots, Instant now, Account owner, Account other, String protectedWeb,
            String protectedGuest, String otherGuest, long liveCodeId, String liveToken, String privateWeb, Account member,
            int cases, int requests) {
        @Override
        public String toString() {
            return "Synthetic Website restore state [REDACTED]";
        }
    }

    public static final class TestClock extends WebsiteSharingClock {
        private volatile Instant value = Instant.now().truncatedTo(ChronoUnit.MICROS);

        @Override
        public Instant now() {
            return value;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Providers {
        @Bean
        @Primary
        WebsiteSharingPolicy websiteHttpPolicy() {
            byte[] key = new byte[32];
            new SecureRandom().nextBytes(key);
            WebsiteSharingPolicy policy = mock(WebsiteSharingPolicy.class);
            when(policy.limiterSecret()).thenReturn(key);
            return policy;
        }

        @Bean
        @Primary
        WebsiteSharingClock websiteHttpClock() {
            return new TestClock();
        }
    }
}
