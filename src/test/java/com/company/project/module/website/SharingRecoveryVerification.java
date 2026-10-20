package com.company.project.module.website;

import com.company.project.VietLineageApplication;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.website.dto.request.CreateAccessCodeRequest;
import com.company.project.module.website.entity.AccessCode;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.model.LocalGrantReview;
import com.company.project.module.website.model.LocalSharingScope;
import com.company.project.module.website.support.LocalProtectedSharingPolicy;
import com.company.project.module.website.support.LocalSharingRuntime;
import com.company.project.module.website.support.WebsiteSharingClock;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchService;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Opt-in test main, never a production launcher. Admission is controller-owned stdin only. */
public final class SharingRecoveryVerification {
    private static final String TITLE = "Synthetic recovery website";
    private static final String DESCRIPTION = "Reviewed synthetic recovery text";
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ServletWebServerApplicationContext application;
    private final JdbcTemplate jdbc;
    private final Path root;
    private final String first;
    private final byte[] key = new byte[32];
    private final List<String> cases = new ArrayList<>();
    private Instant time;
    private Instant started;
    private Instant deadline;
    private LocalSharingScope scope;
    private Child child;
    private int requests;

    private SharingRecoveryVerification(ServletWebServerApplicationContext application, Path root) {
        this.application = application;
        this.root = root;
        jdbc = application.getBean(JdbcTemplate.class);
        first = origin(application);
        time = application.getBean(RecoveryClock.class).now();
        started = time;
        deadline = started.plusSeconds(604800);
        new SecureRandom().nextBytes(key);
    }

    public static void main(String[] args) {
        try {
            require("true".equals(System.getenv("SHARING_RECOVERY_VERIFY")), "Explicit recovery opt-in required");
            Path root = LocalSharingNativeGuard.requireTarget();
            try (ServletWebServerApplicationContext application = start()) {
                LocalSharingRuntime.verify(application, System.getenv("DB_URL"), root).requireValid();
                if (args.length == 1 && args[0].equals("worker")) {
                    worker(application, root);
                } else {
                    SharingRecoveryVerification verification = new SharingRecoveryVerification(application, root);
                    try {
                        verification.run();
                    } finally {
                        if (verification.child != null) {
                            verification.child.close();
                        }
                        Arrays.fill(verification.key, (byte) 0);
                    }
                }
                application.getBean(PolicyRelay.class).close();
                externalMocks(application);
            }
        } catch (Throwable failure) {
            System.err.println("SHARING RECOVERY FAIL " + failure.getClass().getSimpleName());
            if (failure instanceof CheckFailure) {
                System.err.println("SHARING RECOVERY ASSERTION " + failure.getMessage());
            }
            System.exit(1);
        }
    }

    private static ServletWebServerApplicationContext start() {
        String profiles = "true".equals(System.getenv("DB_BASELINE_VERIFY")) ? "postgres,postgres-fresh-upgrade" : "postgres";
        return (ServletWebServerApplicationContext) new SpringApplicationBuilder(VietLineageApplication.class, Providers.class).run(
                "--spring.profiles.active=" + profiles, "--spring.datasource.url=" + System.getenv("DB_URL"),
                "--spring.datasource.username=vl_donation01f", "--spring.datasource.password=",
                "--spring.jpa.hibernate.ddl-auto=validate", "--spring.flyway.enabled=true",
                "--spring.flyway.baseline-on-migrate=false", "--spring.datasource.hikari.minimum-idle=0",
                "--spring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true", "--app.event-reminders.enabled=false",
                "--management.health.mail.enabled=false", "--server.address=127.0.0.1", "--server.port=0",
                "--server.forward-headers-strategy=NONE", "--logging.level.root=WARN",
                "--logging.level.com.company.project=WARN", "--logging.level.org.springframework.boot.autoconfigure.security=ERROR");
    }

    private void run() throws Exception {
        Map<String, String> mailbox = new ConcurrentHashMap<>();
        MailService mail = application.getBean(MailService.class);
        doAnswer(call -> {
            mailbox.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(mail).sendEmailVerificationOtp(anyString(), anyString());
        Account owner = account(mailbox);
        Account member = account(mailbox);
        require(owner.id() != member.id(), "Distinct verified HTTP actors required");
        pass("verified-http-actors");

        long clan = data(request(first, owner, null, "POST", "/api/v1/clans",
                Map.of("name", "Synthetic recovery clan", "code", "RECOVERY-" + UUID.randomUUID()), 201)).path("id").asLong();
        request(first, owner, null, "POST", "/api/v1/clans/" + clan + "/members", Map.of("userId", member.id()), 201);
        String web = "/api/v1/clans/" + clan + "/website";
        String slug = "synthetic-recovery-" + UUID.randomUUID();
        String guest = "/api/v1/public/clan-websites/" + slug;
        JsonNode website = data(request(first, owner, null, "POST", web,
                Map.of("slug", slug, "title", TITLE, "description", DESCRIPTION), 201));
        List<LocalSharingScope.PostReview> posts = new ArrayList<>();
        for (String postSlug : List.of("reviewed-a", "reviewed-b")) {
            JsonNode post = data(request(first, owner, null, "POST", web + "/posts",
                    Map.of("slug", postSlug, "title", "Synthetic reviewed article", "content", "Reviewed synthetic article text"), 201));
            posts.add(new LocalSharingScope.PostReview(post.path("id").asLong(), post.path("version").asLong(), postSlug,
                    "Synthetic reviewed article", "Reviewed synthetic article text", null));
        }
        scope = new LocalSharingScope(clan, website.path("id").asLong(), owner.id(), website.path("version").asLong(),
                WebsiteVisibility.PRIVATE, slug, TITLE, DESCRIPTION, posts);
        request(first, null, null, "GET", guest, null, 503);
        application.getBean(PolicyRelay.class).admit(application, root, scope, key, started, deadline);
        request(first, owner, null, "PATCH", web, Map.of("version", 0, "visibility", "PROTECTED"), 200);
        for (var post : posts) {
            request(first, owner, null, "POST", web + "/posts/" + post.id() + "/publish", command(post.draftVersion()), 200);
        }
        request(first, owner, null, "POST", web + "/publish", command(1), 200);
        child = new Child(System.getenv("DB_URL"));
        request(child.origin, null, null, "GET", guest, null, 503);
        child.admit();
        require(data(request(child.origin, member, null, "GET", "/api/v1/users/me", null, 200)).path("id").asLong() == member.id(),
                "Second JVM principal mismatch");
        request(child.origin, member, null, "GET", web + "/content/posts", null, 200);
        pass("closed-startup-reviewed-policy-two-jvms");

        request(first, owner, null, "PATCH", web, Map.of("version", 2, "visibility", "PUBLIC"), 409);
        request(first, owner, null, "POST", web + "/access-codes", Map.of("maxUses", 1), 400);
        request(child.origin, owner, null, "POST", web + "/access-codes",
                Map.of("maxUses", 2, "expiresAt", time.plusSeconds(3600).toString()), 400);
        request(first, owner, null, "POST", web + "/access-codes",
                Map.of("maxUses", 1, "expiresAt", time.plusSeconds(3601).toString()), 400);
        pass("code-caps-across-jvms");

        JsonNode code = newCode(owner, web);
        long codeId = code.at("/metadata/id").asLong();
        List<Result> exchanges = burst(8, index -> request(index % 2 == 0 ? first : child.origin, null, null,
                "POST", guest + "/access", Map.of("code", code.path("code").asText()), -1));
        require(status(exchanges, 200) == 1 && status(exchanges, 404) == 7, "Single-use winners mismatch");
        String grant = data(exchanges.stream().filter(result -> result.status() == 200).findFirst().orElseThrow()).path("accessToken").asText();
        require(number("select used_count from access_codes where id=?", codeId) == 1
                && number("select count(*) from website_access_grants where access_code_id=?", codeId) == 1
                && number("select count(*) from audit_logs where action='WEBSITE_GRANT_ISSUE' and entity_id=?", codeId) == 1,
                "Committed grant/use/audit mismatch");
        pass("single-use-native-two-jvms");
        for (String node : List.of(first, child.origin)) {
            require(data(request(node, null, grant, "GET", guest, null, 200)).path("description").asText().equals(DESCRIPTION),
                    "Reviewed website projection mismatch");
            JsonNode page = data(request(node, null, grant, "GET", guest + "/posts?size=1", null, 200));
            require(page.path("totalElements").asLong() == 2 && page.path("content").size() == 1, "Reviewed SQL paging/count mismatch");
            require(data(request(node, null, grant, "GET", guest + "/posts/reviewed-a", null, 200)).path("content").asText()
                    .equals("Reviewed synthetic article text"), "Reviewed post projection mismatch");
        }
        pass("retained-reviewed-posts-two-jvms");

        advance();
        List<Result> quota = burst(32, index -> request(index % 2 == 0 ? first : child.origin, null, grant, "GET", guest, null, -1,
                "192.0.2." + (index + 1)));
        require(status(quota, 200) == 30 && status(quota, 429) == 2, "Shared quota or actual peer bypassed");
        require(number("select attempts from website_access_budgets where id=0") == 30
                && number("select sum(attempts) from website_access_budgets where id<>0") == 30
                && number("select count(*) from website_access_budgets") == 129, "Durable bounded quota mismatch");
        pass("shared-quota-forwarded-spoof-two-jvms");
        long oldPid = child.process.pid();
        child.close();
        child = new Child(System.getenv("DB_URL"));
        require(child.process.pid() != oldPid, "Restart needs a new owned JVM");
        request(child.origin, null, grant, "GET", guest, null, 503);
        child.admit();
        request(child.origin, null, grant, "GET", guest, null, 429);
        require(number("select attempts from website_access_budgets where id=0") == 30, "Restart reset quota");
        pass("closed-restart-keeps-quota-key-scope");
        setTime(time.minusSeconds(1));
        request(first, null, grant, "GET", guest, null, 503);
        request(child.origin, null, grant, "GET", guest, null, 503);
        require(number("select attempts from website_access_budgets where id=0") == 30, "Clock fault reset counters");
        setTime(time.plusSeconds(1));
        pass("controlled-clock-rollback-fail-closed");

        String restored = "donation01f_" + UUID.randomUUID().toString().replace("-", "") + "_website_local";
        Path dump = root.resolve("sharing-recovery.dump");
        String sourceDatabase = database(System.getenv("DB_URL"));
        pg("pg_dump", List.of("--format=custom", "--file=" + dump, sourceDatabase));
        require(Files.size(dump) > 0, "Backup archive missing");
        pg("pg_restore", List.of("--list", dump.toString()));
        pass("readable-data-filled-backup");
        request(first, owner, null, "POST", web + "/access-codes/" + codeId + "/revoke", Map.of("version", 1), 200);
        request(child.origin, owner, null, "POST", web + "/unpublish", Map.of("version", 2), 200);
        advance();
        deniedBoth(guest, grant, 404);
        require(number("select count(*) from posts where website_id=?", scope.websiteId()) == 2, "Stop erased reviewed posts");
        pass("post-backup-stop-denies-site-list-detail");

        pg("createdb", List.of(restored));
        pg("pg_restore", List.of("--single-transaction", "--exit-on-error", "--no-owner", "--no-acl", "--dbname=" + restored, dump.toString()));
        child.close();
        child = new Child("jdbc:postgresql://127.0.0.1:15442/" + restored);
        deniedNode(child.origin, guest, grant, 503);
        request(child.origin, null, null, "POST", guest + "/access", Map.of("code", code.path("code").asText()), 503);
        JsonNode restoredWebsite = data(request(child.origin, owner, null, "GET", web, null, 200));
        require(restoredWebsite.path("version").asLong() == 2, "Restore did not retain pre-stop revision");
        child.inspect(codeId, scope.websiteId(), 1, 1, 2, 30);
        pass("restore-starts-closed-consumed-code-and-quota-retained");

        // Reconcile trusted post-backup stops via normal owner APIs; never edit flags or counters in SQL.
        request(child.origin, owner, null, "POST", web + "/access-codes/" + codeId + "/revoke", Map.of("version", 1), 200);
        request(child.origin, owner, null, "POST", web + "/unpublish", Map.of("version", 2), 200);
        child.admit();
        deniedNode(child.origin, guest, grant, 404);
        request(child.origin, null, null, "POST", guest + "/access", Map.of("code", code.path("code").asText()), 404);
        child.inspect(codeId, scope.websiteId(), 1, 1, 2, -1);
        pass("restore-reconciles-stops-without-reopening-or-replaying");
        child.close();
        child = new Child(System.getenv("DB_URL"));
        child.admit();
        deniedBoth(guest, grant, 404);
        pass("restart-does-not-restore-withdrawn-content");

        advance();
        jdbc.update("delete from website_access_budgets where id=0");
        deniedBoth(guest, grant, 503);
        require(number("select count(*) from website_access_budgets where id=0") == 0
                && number("select used_count from access_codes where id=?", codeId) == 1, "Missing state manufactured fallback/reset");
        pass("missing-store-state-no-jvm-fallback");
        setTime(deadline);
        deniedBoth(guest, grant, 503);
        child.close();
        child = new Child(System.getenv("DB_URL"));
        require(!child.admit(), "Expired original manifest admitted after restart");
        deniedNode(child.origin, guest, grant, 503);
        require(number("select used_count from access_codes where id=?", codeId) == 1, "Deadline reset usage history");
        pass("original-deadline-not-extended-on-restart");
        verify(mail, times(2)).sendEmailVerificationOtp(anyString(), anyString());
        Map<String, Object> summary = Map.of("cases", cases, "passed", cases.size(), "failures", 0, "requests", requests,
                "processes", 2, "mockMail", 2, "clock", "controlled fixture clock", "activation", false);
        Files.writeString(root.resolve("sharing-recovery-summary.json"), json.writeValueAsString(summary), StandardCharsets.UTF_8);
        System.out.println("SHARING RECOVERY SUMMARY " + json.writeValueAsString(summary));
    }

    private void deniedBoth(String guest, String grant, int expected) throws Exception {
        for (String node : List.of(first, child.origin)) {
            deniedNode(node, guest, grant, expected);
        }
    }

    private void deniedNode(String node, String guest, String grant, int expected) throws Exception {
        for (String suffix : List.of("", "/posts", "/posts/reviewed-a")) {
            request(node, null, grant, "GET", guest + suffix, null, expected);
        }
    }

    private JsonNode newCode(Account owner, String web) throws Exception {
        return data(request(first, owner, null, "POST", web + "/access-codes",
                Map.of("maxUses", 1, "expiresAt", time.plusSeconds(3600).toString()), 201));
    }

    private Account account(Map<String, String> mailbox) throws Exception {
        String email = "sharing-recovery-" + UUID.randomUUID() + "@example.test";
        String password = "Synthetic-" + UUID.randomUUID() + "-Aa1!";
        JsonNode user = data(request(first, null, null, "POST", "/api/v1/auth/register",
                Map.of("email", email, "password", password, "fullName", "Synthetic recovery actor"), 201));
        request(first, null, null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 403);
        String otp = mailbox.remove(email);
        require(otp != null, "Mock verification OTP missing");
        request(first, null, null, "POST", "/api/v1/auth/verify-email", Map.of("email", email, "otp", otp), 200);
        JsonNode login = data(request(first, null, null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 200));
        require(login.path("user").path("id").asLong() == user.path("id").asLong(), "Verified login principal mismatch");
        Account actor = new Account(user.path("id").asLong(), login.path("accessToken").asText());
        require(data(request(first, actor, null, "GET", "/api/v1/users/me", null, 200)).path("id").asLong() == actor.id(),
                "HTTP token identity mismatch");
        return actor;
    }

    private Result request(String node, Account actor, String grant, String method, String path, Object body, int expected,
            String... spoof) throws Exception {
        require(node.equals(first) || (child != null && node.equals(child.origin)), "Foreign HTTP origin prohibited");
        var builder = HttpRequest.newBuilder(URI.create(node + path)).timeout(Duration.ofSeconds(40));
        if (actor != null) {
            builder.header("Authorization", "Bearer " + actor.token());
        }
        if (grant != null) {
            builder.header("X-Website-Access-Token", grant);
        }
        if (spoof.length != 0) {
            builder.header("X-Forwarded-For", spoof[0]).header("Forwarded", "for=" + spoof[0]);
        }
        if (body != null) {
            builder.header("Content-Type", "application/json");
        }
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body), StandardCharsets.UTF_8));
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode value = json.readTree(response.body());
        require(expected < 0 || response.statusCode() == expected, "HTTP expected" + expected + " actual" + response.statusCode());
        boolean legacyCreate = method.equals("POST") && response.statusCode() == 201
                && (path.equals("/api/v1/clans") || path.matches("/api/v1/clans/[0-9]+/members"));
        require(value.path("status").asInt() == (legacyCreate ? 200 : response.statusCode()), "JSON status mismatch");
        if (path.contains("/website") || path.startsWith("/api/v1/public/clan-websites/")) {
            require(response.headers().firstValue("Cache-Control").orElse("").contains("no-store")
                    && response.headers().firstValue("Referrer-Policy").orElse("").equals("no-referrer"), "Privacy headers missing");
        }
        if (response.statusCode() >= 400) {
            require(!value.has("data") && !value.toString().matches("(?s).*(email|phone|passwordHash|tokenDigest|codeDigest|Reviewed synthetic).*"),
                    "Denial leaked private data");
        }
        synchronized (this) {
            requests++;
        }
        return new Result(response.statusCode(), value);
    }

    private List<Result> burst(int clients, Call call) throws Exception {
        var executor = Executors.newFixedThreadPool(clients);
        var ready = new CyclicBarrier(clients);
        try {
            List<Future<Result>> futures = new ArrayList<>();
            for (int i = 0; i < clients; i++) {
                int index = i;
                futures.add(executor.submit(() -> {
                    ready.await(20, TimeUnit.SECONDS);
                    return call.run(index);
                }));
            }
            List<Result> result = new ArrayList<>();
            for (var future : futures) {
                result.add(future.get(90, TimeUnit.SECONDS));
            }
            return result;
        } finally {
            executor.shutdownNow();
            require(executor.awaitTermination(10, TimeUnit.SECONDS), "Owned burst workers did not stop");
        }
    }

    private void advance() throws Exception {
        setTime(time.plusSeconds(61));
    }

    private void setTime(Instant value) throws Exception {
        time = value;
        application.getBean(RecoveryClock.class).time = value;
        child.send(Map.of("action", "clock", "time", value.toString()));
    }

    private long number(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private void pass(String label) {
        cases.add(label);
        System.out.println("SHARING RECOVERY PASS " + label);
    }

    private void pg(String tool, List<String> extra) throws Exception {
        Path binary = Path.of(System.getenv("DONATION01F_PG_BIN"), tool + ".exe").toRealPath();
        List<String> args = new ArrayList<>(List.of(binary.toString()));
        if (!extra.contains("--list")) {
            args.addAll(List.of("--no-password", "-h", "127.0.0.1", "-p", "15442", "-U", "vl_donation01f"));
        }
        args.addAll(extra);
        Process process = new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(root.resolve("sharing-" + tool + ".log").toFile()).start();
        try {
            require(process.waitFor(90, TimeUnit.SECONDS) && process.exitValue() == 0, "Owned backup tool failed " + tool);
        } finally {
            if (process.isAlive()) {
                process.destroy();
                require(process.waitFor(15, TimeUnit.SECONDS), "Owned backup helper did not stop");
            }
        }
    }

    private static String database(String url) {
        require(url != null && url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_website_local"),
                "Owned recovery database required");
        return url.substring(url.lastIndexOf('/') + 1);
    }

    private static String origin(ServletWebServerApplicationContext application) {
        int port = application.getWebServer().getPort();
        require(port > 0 && port != 8080, "Owned ephemeral HTTP port required");
        return "http://127.0.0.1:" + port;
    }

    private static Map<String, Object> command(long version) {
        return Map.of("version", version, "acknowledgeAudienceDisclosure", true);
    }

    private static JsonNode data(Result result) {
        return result.body().path("data");
    }

    private static long status(List<Result> results, int value) {
        return results.stream().filter(result -> result.status() == value).count();
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new CheckFailure(message);
        }
    }

    private static void externalMocks(ConfigurableApplicationContext context) {
        verifyNoInteractions(context.getBean(TwilioVerifyClient.class), context.getBean(GoongMapsService.class),
                context.getBean(StorageService.class), context.getBean(EvidenceFileStorage.class));
    }

    private final class Child implements AutoCloseable {
        private final Process process;
        private final PrintWriter input;
        private final Path directory;
        private final String origin;
        private int serial;
        private boolean closed;

        private Child(String url) throws Exception {
            database(url);
            directory = Files.createDirectory(root.resolve("sharing-worker-" + UUID.randomUUID()));
            ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java.exe").toString(),
                    "-Duser.timezone=UTC", "-cp", System.getProperty("java.class.path"), SharingRecoveryVerification.class.getName(), "worker");
            builder.environment().put("DB_URL", url);
            builder.environment().put("SPRING_DATASOURCE_URL", url);
            builder.environment().put("SHARING_RECOVERY_WORKER_DIR", directory.toString());
            builder.environment().put("SHARING_RECOVERY_CLOCK", time.toString());
            builder.redirectErrorStream(true).redirectOutput(directory.resolve("worker.log").toFile());
            process = builder.start();
            input = new PrintWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8), true);
            try {
                Path ready = directory.resolve("ready.json");
                awaitFile(ready, process, 180);
                JsonNode state = json.readTree(Files.readString(ready));
                require(state.path("pid").asLong() == process.pid() && state.path("port").asInt() != 8080,
                        "Owned worker PID/port mismatch");
                origin = "http://127.0.0.1:" + state.path("port").asInt();
                require(process.pid() != ProcessHandle.current().pid() && !origin.equals(first),
                        "Distinct owned JVMs and ports required");
            } catch (Exception | AssertionError failure) {
                input.close();
                process.destroy();
                require(process.waitFor(30, TimeUnit.SECONDS), "Failed owned worker did not stop");
                throw failure;
            }
        }

        private boolean admit() throws Exception {
            return send(Map.of("action", "admit", "scope", scope, "key", Base64.getEncoder().encodeToString(key),
                    "started", started.toString(), "deadline", deadline.toString())).path("accepted").asBoolean();
        }

        private void inspect(long codeId, long websiteId, int used, int grants, int posts, int attempts) throws Exception {
            JsonNode state = send(Map.of("action", "inspect", "code", codeId, "website", websiteId));
            require(state.path("used").asInt() == used && state.path("grants").asInt() == grants && state.path("posts").asInt() == posts,
                    "Restored immutable/usage census mismatch");
            require(attempts < 0 || state.path("attempts").asInt() == attempts, "Restore reset quota counters");
        }

        private JsonNode send(Map<String, Object> values) throws Exception {
            Map<String, Object> message = new LinkedHashMap<>(values);
            message.put("id", ++serial);
            input.println(json.writeValueAsString(message));
            require(!input.checkError(), "Owned worker stdin unavailable");
            Path response = directory.resolve("ack-" + serial + ".json");
            awaitFile(response, process, 30);
            return json.readTree(Files.readString(response));
        }

        @Override
        public void close() throws Exception {
            if (closed) {
                return;
            }
            input.close();
            if (!process.waitFor(45, TimeUnit.SECONDS)) {
                process.destroy();
                require(process.waitFor(30, TimeUnit.SECONDS), "Owned worker did not stop");
                throw new CheckFailure("Owned worker required forced cleanup");
            }
            closed = true;
            require(process.exitValue() == 0, "Owned worker failed");
        }
    }

    private static void awaitFile(Path path, Process process, int seconds) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        try (WatchService watch = path.getFileSystem().newWatchService()) {
            path.getParent().register(watch, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            while (!Files.exists(path)) {
                require(process.isAlive(), "Owned worker exited before acknowledgement");
                long left = until - System.nanoTime();
                require(left > 0, "Owned worker acknowledgement timeout");
                var event = watch.poll(Math.min(left, TimeUnit.SECONDS.toNanos(1)), TimeUnit.NANOSECONDS);
                if (event != null) {
                    event.pollEvents();
                    event.reset();
                }
            }
        }
    }

    private static void worker(ServletWebServerApplicationContext application, Path root) throws Exception {
        Path directory = Path.of(System.getenv("SHARING_RECOVERY_WORKER_DIR")).toRealPath();
        require(directory.getParent().equals(root) && directory.getFileName().toString().startsWith("sharing-worker-"),
                "Owned worker directory required");
        ObjectMapper json = application.getBean(ObjectMapper.class);
        publish(json, directory.resolve("ready.json"), Map.of("pid", ProcessHandle.current().pid(), "port", application.getWebServer().getPort()));
        try (BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = input.readLine()) != null) {
                JsonNode command = json.readTree(line);
                Map<String, Object> reply;
                switch (command.path("action").asText()) {
                    case "clock" -> {
                        application.getBean(RecoveryClock.class).time = Instant.parse(command.path("time").asText());
                        reply = Map.of("accepted", true);
                    }
                    case "admit" -> {
                        byte[] key = Base64.getDecoder().decode(command.path("key").asText());
                        try {
                            application.getBean(PolicyRelay.class).admit(application, root,
                                    json.treeToValue(command.path("scope"), LocalSharingScope.class), key,
                                    Instant.parse(command.path("started").asText()), Instant.parse(command.path("deadline").asText()));
                            reply = Map.of("accepted", true);
                        } catch (WebsiteException unavailable) {
                            reply = Map.of("accepted", false);
                        } finally {
                            Arrays.fill(key, (byte) 0);
                        }
                    }
                    case "inspect" -> {
                        JdbcTemplate jdbc = application.getBean(JdbcTemplate.class);
                        long code = command.path("code").asLong();
                        long website = command.path("website").asLong();
                        reply = Map.of("used", jdbc.queryForObject("select used_count from access_codes where id=?", Integer.class, code),
                                "grants", jdbc.queryForObject("select count(*) from website_access_grants where access_code_id=?", Long.class, code),
                                "posts", jdbc.queryForObject("select count(*) from posts where website_id=?", Long.class, website),
                                "attempts", jdbc.queryForObject("select attempts from website_access_budgets where id=0", Integer.class));
                    }
                    default -> throw new CheckFailure("Unknown owned worker action");
                }
                publish(json, directory.resolve("ack-" + command.path("id").asInt() + ".json"), reply);
            }
        }
    }

    private static void publish(ObjectMapper json, Path path, Object value) throws Exception {
        Path pending = path.resolveSibling(path.getFileName() + ".tmp");
        Files.writeString(pending, json.writeValueAsString(value), StandardCharsets.UTF_8);
        Files.move(pending, path);
    }

    private record Account(long id, String token) {
        @Override
        public String toString() {
            return "REDACTED";
        }
    }

    private record Result(int status, JsonNode body) {
        @Override
        public String toString() {
            return "REDACTED";
        }
    }

    private interface Call {
        Result run(int index) throws Exception;
    }

    private static final class CheckFailure extends AssertionError {
        private CheckFailure(String message) {
            super(message);
        }
    }

    public static final class RecoveryClock extends WebsiteSharingClock {
        private volatile Instant time = Instant.parse(System.getenv("SHARING_RECOVERY_CLOCK"));

        @Override
        public Instant now() {
            return time;
        }
    }

    public static final class PolicyRelay implements WebsiteSharingPolicy, AutoCloseable {
        private volatile LocalProtectedSharingPolicy policy;

        private synchronized void admit(ServletWebServerApplicationContext application, Path root, LocalSharingScope scope,
                byte[] key, Instant started, Instant deadline) {
            require(policy == null, "Already admitted test runtime");
            policy = new LocalProtectedSharingPolicy(LocalSharingRuntime.verify(application, System.getenv("DB_URL"), root),
                    application.getBean(RecoveryClock.class), started, deadline, scope, key,
                    application.getEnvironment().getRequiredProperty("app.jwt.secret").getBytes(StandardCharsets.UTF_8),
                    application.getEnvironment().getRequiredProperty("app.otp.pepper").getBytes(StandardCharsets.UTF_8));
        }

        private LocalProtectedSharingPolicy active() {
            LocalProtectedSharingPolicy current = policy;
            if (current == null) {
                throw WebsiteException.unavailable();
            }
            return current;
        }

        @Override
        public void requireApproved() {
            active().requireApproved();
        }

        @Override
        public byte[] limiterSecret() {
            return active().limiterSecret();
        }

        @Override
        public void requireAudience(ClanWebsite website, WebsiteVisibility audience, String title, String description) {
            active().requireAudience(website, audience, title, description);
        }

        @Override
        public void requireWebsitePublication(ClanWebsite website) {
            active().requireWebsitePublication(website);
        }

        @Override
        public void requirePostPublication(Post post) {
            active().requirePostPublication(post);
        }

        @Override
        public void requireCode(ClanWebsite website, Instant now, CreateAccessCodeRequest request) {
            active().requireCode(website, now, request);
        }

        @Override
        public void requireExchange(ClanWebsite website, AccessCode code) {
            active().requireExchange(website, code);
        }

        @Override
        public LocalSharingScope localScope(String slug) {
            return active().localScope(slug);
        }

        @Override
        public boolean acceptsLocalGrant(LocalGrantReview grant) {
            return active().acceptsLocalGrant(grant);
        }

        @Override
        public synchronized void close() {
            if (policy != null) {
                policy.close();
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @Import(LocalSharingHttpConfiguration.class)
    public static class Providers {
        @Bean
        @Primary
        MailService recoveryMail() {
            return mock(MailService.class);
        }

        @Bean
        @Primary
        TwilioVerifyClient recoveryTwilio() {
            return mock(TwilioVerifyClient.class);
        }

        @Bean
        @Primary
        GoongMapsService recoveryGoong() {
            return mock(GoongMapsService.class);
        }

        @Bean
        @Primary
        StorageService recoveryStorage() {
            return mock(StorageService.class);
        }

        @Bean
        @Primary
        EvidenceFileStorage recoveryEvidence() {
            return mock(EvidenceFileStorage.class);
        }

        @Bean
        @Primary
        RecoveryClock recoveryClock() {
            return new RecoveryClock();
        }

        @Bean
        @Primary
        PolicyRelay recoveryPolicy() {
            return new PolicyRelay();
        }
    }
}
