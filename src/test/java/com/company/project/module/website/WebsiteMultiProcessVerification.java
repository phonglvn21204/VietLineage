package com.company.project.module.website;

import com.company.project.VietLineageApplication;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.support.WebsiteSharingClock;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import javax.sql.DataSource;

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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** Explicit test main only: two real Tomcat JVMs, bounded coordination, no extra HTTP endpoints. */
public final class WebsiteMultiProcessVerification {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ConfigurableApplicationContext context;
    private final JdbcTemplate jdbc;
    private final Path root;
    private final String first;
    private final List<Map<String, Object>> cases = new ArrayList<>();
    private Child child;
    private String second;
    private Instant time;

    private WebsiteMultiProcessVerification(ConfigurableApplicationContext context, Path root) {
        this.context = context;
        this.root = root;
        jdbc = context.getBean(JdbcTemplate.class);
        first = origin(context);
        time = context.getBean(LoadClock.class).now();
    }

    public static void main(String[] args) {
        try {
            Path root = WebsiteLoadGuard.requireOwnedTarget();
            try (ConfigurableApplicationContext context = start()) {
                runtime(context, root);
                if (args.length == 1 && args[0].equals("worker")) {
                    worker(context, root);
                } else {
                    WebsiteMultiProcessVerification verification = new WebsiteMultiProcessVerification(context, root);
                    try {
                        verification.run();
                    } finally {
                        if (verification.child != null) {
                            verification.child.close();
                        }
                    }
                }
                externalMocks(context);
            }
        } catch (Throwable failure) {
            System.err.println("WEBSITE MULTIPROCESS FAIL " + failure.getClass().getSimpleName());
            if (failure instanceof CheckFailure) {
                System.err.println("WEBSITE MULTIPROCESS ASSERTION " + failure.getMessage());
            }
            System.exit(1);
        }
    }

    private static ConfigurableApplicationContext start() {
        String profiles = "true".equals(System.getenv("DB_BASELINE_VERIFY")) ? "postgres,postgres-fresh-upgrade" : "postgres";
        return new SpringApplicationBuilder(VietLineageApplication.class, Providers.class).run(
                "--spring.profiles.active=" + profiles, "--spring.datasource.url=" + System.getenv("DB_URL"),
                "--spring.datasource.username=vl_donation01f", "--spring.datasource.password=",
                "--spring.jpa.hibernate.ddl-auto=validate", "--spring.flyway.enabled=true",
                "--spring.flyway.baseline-on-migrate=false", "--spring.datasource.hikari.minimum-idle=0",
                "--spring.jpa.properties.hibernate.generate_statistics=true", "--spring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true",
                "--app.event-reminders.enabled=false", "--management.health.mail.enabled=false",
                "--server.address=127.0.0.1", "--server.port=0", "--logging.level.root=WARN",
                "--logging.level.com.company.project=WARN", "--logging.level.org.springframework.boot.autoconfigure.security=ERROR");
    }

    private static String origin(ConfigurableApplicationContext context) {
        int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        require(port != 8080, "Existing backend prohibited");
        return "http://127.0.0.1:" + port;
    }

    private static void runtime(ConfigurableApplicationContext context, Path root) throws Exception {
        try (var connection = context.getBean(DataSource.class).getConnection(); var statement = connection.createStatement()) {
            require(connection.getMetaData().getURL().equals(System.getenv("DB_URL"))
                    && connection.getMetaData().getDatabaseMajorVersion() == 16, "Effective runtime JDBC mismatch");
            try (var rows = statement.executeQuery("show data_directory")) {
                require(rows.next() && Path.of(rows.getString(1)).toRealPath().equals(root.resolve("pgdata").toRealPath()),
                        "Effective runtime cluster mismatch");
            }
        }
        origin(context);
    }

    private void run() throws Exception {
        child = new Child();
        second = child.origin;
        require(child.pid != ProcessHandle.current().pid() && !first.equals(second), "Distinct JVMs/ports required");
        Map<String, String> mailbox = new ConcurrentHashMap<>();
        doAnswer(call -> {
            mailbox.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(context.getBean(MailService.class)).sendEmailVerificationOtp(anyString(), anyString());
        Account owner = account(mailbox);
        Account member = account(mailbox);
        require(owner.id != member.id, "Distinct HTTP principals required");
        require(data(request(second, member, null, "GET", "/api/v1/users/me", null, 200)).path("id").asLong() == member.id,
                "Second JVM JWT principal mismatch");
        pass("verified-http-principals-cross-jvm", Map.of("processes", 2));

        long clan = data(request(first, owner, null, "POST", "/api/v1/clans",
                Map.of("name", "Synthetic multiprocess", "code", "WL-" + UUID.randomUUID()), 201)).path("id").asLong();
        request(first, owner, null, "POST", "/api/v1/clans/" + clan + "/members", Map.of("userId", member.id), 201);
        Site published = site(owner, clan, "PUBLIC");
        JsonNode post = data(request(first, owner, null, "POST", published.web + "/posts",
                Map.of("slug", "reviewed", "title", "Synthetic", "content", "Synthetic reviewed text"), 201));
        request(first, owner, null, "POST", published.web + "/posts/" + post.path("id").asLong() + "/publish", command(post), 200);
        WebsiteLoadVerification.seed(jdbc, published.id, owner.id, 50000);
        readBurst(member, published);

        long otherClan = data(request(first, owner, null, "POST", "/api/v1/clans",
                Map.of("name", "Synthetic other scope", "code", "WL-" + UUID.randomUUID()), 201)).path("id").asLong();
        Site protectedSite = site(owner, otherClan, "PROTECTED");
        request(first, member, null, "GET", protectedSite.web + "/content/posts", null, 404);
        request(second, member, null, "GET", protectedSite.web + "/content/posts", null, 404);
        advance();
        JsonNode code = newCode(owner, protectedSite);
        long codeId = code.at("/metadata/id").asLong();
        List<Result> exchanges = burst(8, index -> request(index % 2 == 0 ? first : second, null, null,
                "POST", protectedSite.guest + "/access", Map.of("code", code.path("code").asText()), -1));
        require(status(exchanges, 200) == 1 && status(exchanges, 404) == 7, "Single-use exchange winner/loser mismatch");
        String grant = data(exchanges.stream().filter(result -> result.status == 200).findFirst().orElseThrow()).path("accessToken").asText();
        request(first, null, grant, "GET", protectedSite.guest, null, 200);
        request(second, null, grant, "GET", protectedSite.guest, null, 200);
        require(number("select used_count from access_codes where id=?", codeId) == 1
                && number("select count(*) from website_access_grants where access_code_id=?", codeId) == 1
                && number("select count(*) from audit_logs where action='WEBSITE_GRANT_ISSUE' and entity_id=?", codeId) == 1,
                "Grant/use/audit not atomic");
        pass("single-use-exchange-two-jvms", Map.of("requests", 8, "success", 1, "denied", 7));

        advance();
        List<Result> quota = burst(32, index -> request(index % 2 == 0 ? first : second, null, null, "GET", published.guest, null, -1));
        require(status(quota, 200) == 30 && status(quota, 429) == 2, "Shared peer quota bypassed");
        require(number("select attempts from website_access_budgets where id=0") == 30
                && number("select sum(attempts) from website_access_budgets where id<>0") == 30, "Shared quota counters mismatch");
        pass("shared-peer-quota-two-jvms", Map.of("requests", 32, "success", 30, "limited", 2));
        child.close();
        child = new Child();
        second = child.origin;
        child.command(time);
        request(second, null, null, "GET", published.guest, null, 429);
        require(number("select attempts from website_access_budgets where id=0") == 30, "Restart reset committed budget");
        pass("quota-survives-jvm-restart", Map.of("status", 429));

        advance();
        jdbc.update("delete from website_access_budgets where id=0");
        try {
            request(first, null, null, "GET", published.guest, null, 503);
            request(second, null, null, "GET", published.guest, null, 503);
            require(number("select count(*) from website_access_grants where access_code_id=?", codeId) == 1,
                    "Unavailable limiter changed grants");
        } finally {
            jdbc.update("insert into website_access_budgets(id,attempts) values(0,0)");
        }
        pass("missing-db-budget-no-local-fallback", Map.of("processesDenied", 2));

        for (boolean authorizedFirst : List.of(true, false)) {
            stoppedRead(owner, protectedSite, true, authorizedFirst);
            stoppedRead(owner, published, false, authorizedFirst);
            republish(owner, published);
        }
        long patchClan = data(request(first, owner, null, "POST", "/api/v1/clans",
                Map.of("name", "Synthetic patch", "code", "WL-" + UUID.randomUUID()), 201)).path("id").asLong();
        Site draft = draft(owner, patchClan);
        List<Result> patches = burst(2, index -> request(index == 0 ? first : second, owner, null, "PATCH", draft.web,
                Map.of("version", 0, "title", "Synthetic winner " + index), -1));
        require(status(patches, 200) == 1 && status(patches, 409) == 1, "Cross-JVM version winner mismatch");
        require(number("select version from clan_websites where id=?", draft.id) == 1
                && number("select count(*) from audit_logs where action='WEBSITE_UPDATE' and entity_id=?", draft.id) == 1,
                "Cross-JVM PATCH not atomic");
        String winner = data(patches.stream().filter(result -> result.status == 200).findFirst().orElseThrow()).path("title").asText();
        require(winner.equals(jdbc.queryForObject("select title from clan_websites where id=?", String.class, draft.id)),
                "Cross-JVM PATCH lost winner content");
        pass("same-version-patch-two-jvms", Map.of("success", 1, "conflict", 1));

        Map<String, Object> summary = Map.of("processes", 2, "cases", cases, "passed", cases.size(), "failures", 0,
                "posts", 50001, "published", 35001, "clock", "controlled monotonic test clock", "transport", "Java HttpClient real loopback HTTP");
        Files.writeString(root.resolve("website-multiprocess-summary.json"), json.writeValueAsString(summary), StandardCharsets.UTF_8);
        System.out.println("WEBSITE MULTIPROCESS SUMMARY " + json.writeValueAsString(summary));
    }

    private void readBurst(Account member, Site site) throws Exception {
        long versions = number("select sum(version) from posts where website_id=?", site.id);
        long start = System.nanoTime();
        List<Result> reads = burst(8, index -> {
            Result last = null;
            for (int sample = 0; sample < 10; sample++) {
                int page = (index + sample) % 2 == 0 ? 0 : 350;
                last = request(index % 2 == 0 ? first : second, member, null, "GET",
                        site.web + "/content/posts?page=" + page + "&size=100", null, 200);
                JsonNode value = data(last);
                require(value.path("totalElements").asInt() == 35001 && value.path("content").size() == (page == 0 ? 100 : 1),
                        "Large HTTP paging/count mismatch");
                value.path("content").forEach(row -> {
                    List<String> allowed = List.of("slug", "title", "excerpt", "publishedAt");
                    row.fieldNames().forEachRemaining(field -> require(allowed.contains(field), "Summary projected private data"));
                });
            }
            return last;
        });
        require(status(reads, 200) == 8 && number("select sum(version) from posts where website_id=?", site.id) == versions,
                "Concurrent read mutated data");
        pass("large-paging-read-burst-two-jvms", Map.of("requests", 80, "clients", 8,
                "batchElapsedMs", (System.nanoTime() - start) / 1_000_000.0));
    }

    private void stoppedRead(Account owner, Site site, boolean revoke, boolean authorizedFirst) throws Exception {
        advance();
        String token = null;
        JsonNode code = null;
        if (revoke) {
            code = newCode(owner, site);
            token = data(request(second, null, null, "POST", site.guest + "/access", Map.of("code", code.path("code").asText()), 200))
                    .path("accessToken").asText();
        }
        Probe probe = context.getBean(Probe.class);
        probe.arm(site.slug, authorizedFirst);
        var executor = Executors.newSingleThreadExecutor();
        try {
            String bearer = token;
            Future<Result> reading = executor.submit(() -> request(first, null, bearer, "GET", site.guest, null, authorizedFirst ? 200 : 404));
            require(probe.arrived.await(30, TimeUnit.SECONDS), "Read boundary not reached");
            if (revoke) {
                request(second, owner, null, "POST", site.web + "/access-codes/" + code.at("/metadata/id").asLong() + "/revoke",
                        Map.of("version", 1), 200);
            } else {
                JsonNode current = data(request(second, owner, null, "GET", site.web, null, 200));
                request(second, owner, null, "POST", site.web + "/unpublish", Map.of("version", current.path("version").asLong()), 200);
            }
            probe.release.countDown();
            reading.get(40, TimeUnit.SECONDS);
            for (String origin : List.of(first, second)) {
                request(origin, null, token, "GET", site.guest, null, 404);
                request(origin, null, token, "GET", site.guest + "/posts", null, 404);
                request(origin, null, token, "GET", site.guest + "/posts/reviewed", null, 404);
            }
            if (revoke) {
                require(number("select used_count from access_codes where id=?", code.at("/metadata/id").asLong()) == 1,
                        "Revocation erased use history");
            } else {
                require(number("select count(*) from posts where website_id=?", site.id) == 50001, "Stop erased posts");
            }
            pass((revoke ? "code-revoke" : "unpublish") + (authorizedFirst ? "-authorized-read-first" : "-stop-before-query"),
                    Map.of("inFlightStatus", authorizedFirst ? 200 : 404, "subsequentDenied", 6));
        } finally {
            probe.release.countDown();
            probe.slug = null;
            executor.shutdownNow();
            require(executor.awaitTermination(10, TimeUnit.SECONDS), "Read executor did not stop");
        }
    }

    private Site republish(Account owner, Site site) throws Exception {
        JsonNode current = data(request(first, owner, null, "GET", site.web, null, 200));
        request(first, owner, null, "POST", site.web + "/publish", command(current), 200);
        return site;
    }

    private Site draft(Account owner, long clan) throws Exception {
        String web = "/api/v1/clans/" + clan + "/website";
        String slug = "synthetic-mp-" + UUID.randomUUID();
        JsonNode value = data(request(first, owner, null, "POST", web,
                Map.of("slug", slug, "title", "Synthetic", "description", "Synthetic reviewed text"), 201));
        return new Site(value.path("id").asLong(), slug, web, "/api/v1/public/clan-websites/" + slug);
    }

    private Site site(Account owner, long clan, String visibility) throws Exception {
        Site site = draft(owner, clan);
        JsonNode value = data(request(first, owner, null, "PATCH", site.web, Map.of("version", 0, "visibility", visibility), 200));
        request(first, owner, null, "POST", site.web + "/publish", command(value), 200);
        return site;
    }

    private JsonNode newCode(Account owner, Site site) throws Exception {
        return data(request(first, owner, null, "POST", site.web + "/access-codes", Map.of("maxUses", 1), 201));
    }

    private Account account(Map<String, String> mailbox) throws Exception {
        String email = "website-load-" + UUID.randomUUID() + "@example.test";
        String password = "Test-" + UUID.randomUUID() + "-Aa1!";
        JsonNode user = data(request(first, null, null, "POST", "/api/v1/auth/register",
                Map.of("email", email, "password", password, "fullName", "Synthetic test"), 201));
        request(first, null, null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 403);
        String otp = mailbox.remove(email);
        require(otp != null, "Mock mailbox missing OTP");
        request(first, null, null, "POST", "/api/v1/auth/verify-email", Map.of("email", email, "otp", otp), 200);
        JsonNode login = data(request(first, null, null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 200));
        require(login.path("user").path("id").asLong() == user.path("id").asLong(), "Login identity mismatch");
        Account account = new Account(user.path("id").asLong(), login.path("accessToken").asText());
        require(data(request(first, account, null, "GET", "/api/v1/users/me", null, 200)).path("id").asLong() == account.id,
                "Authenticated principal mismatch");
        return account;
    }

    private Result request(String origin, Account account, String grant, String method, String path, Object body, int expected) throws Exception {
        require(origin.equals(first) || origin.equals(second), "Foreign HTTP origin prohibited");
        var builder = HttpRequest.newBuilder(URI.create(origin + path)).timeout(Duration.ofSeconds(40));
        if (account != null) {
            builder.header("Authorization", "Bearer " + account.token);
        }
        if (grant != null) {
            builder.header("X-Website-Access-Token", grant);
        }
        if (body != null) {
            builder.header("Content-Type", "application/json");
        }
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body), StandardCharsets.UTF_8));
        var response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode value = json.readTree(response.body());
        require(expected < 0 || response.statusCode() == expected, "HTTP status expected" + expected + " actual" + response.statusCode());
        int envelope = response.statusCode();
        // Existing Clan create/member APIs use success(200) with HTTP201; Website APIs use exact status.
        if (method.equals("POST") && response.statusCode() == 201
                && (path.equals("/api/v1/clans") || path.matches("/api/v1/clans/[0-9]+/members"))) {
            envelope = 200;
        }
        require(value.path("status").asInt() == envelope, "HTTP envelope status mismatch");
        if (path.contains("/website") || path.startsWith("/api/v1/public/clan-websites/")) {
            require(response.headers().firstValue("Cache-Control").orElse("").contains("no-store")
                    && response.headers().firstValue("Referrer-Policy").orElse("").equals("no-referrer"), "Missing privacy headers");
        }
        if (response.statusCode() >= 400) {
            require(!value.has("data") && !value.toString().matches("(?s).*(email|phone|passwordHash|tokenDigest|codeDigest).*"), "Denial leaked data");
        }
        return new Result(response.statusCode(), value);
    }

    private List<Result> burst(int clients, Call call) throws Exception {
        var executor = Executors.newFixedThreadPool(clients);
        CyclicBarrier ready = new CyclicBarrier(clients);
        try {
            List<Future<Result>> futures = new ArrayList<>();
            for (int index = 0; index < clients; index++) {
                int client = index;
                futures.add(executor.submit(() -> {
                    ready.await(20, TimeUnit.SECONDS);
                    return call.run(client);
                }));
            }
            List<Result> results = new ArrayList<>();
            for (Future<Result> future : futures) {
                results.add(future.get(90, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
            require(executor.awaitTermination(10, TimeUnit.SECONDS), "Burst executor did not stop");
        }
    }

    private void advance() throws Exception {
        time = time.plusSeconds(61);
        context.getBean(LoadClock.class).time = time;
        child.command(time);
    }

    private void pass(String label, Map<String, Object> detail) {
        Map<String, Object> row = new HashMap<>(detail);
        row.put("case", label);
        row.put("result", "PASS");
        cases.add(row);
        System.out.println("WEBSITE MULTIPROCESS PASS " + label);
    }

    private long number(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private static long status(List<Result> results, int status) {
        return results.stream().filter(result -> result.status == status).count();
    }

    private static JsonNode data(Result result) {
        return result.body.path("data");
    }

    private static Map<String, Object> command(JsonNode row) {
        return Map.of("version", row.path("version").asLong(), "acknowledgeAudienceDisclosure", true);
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
        private final long pid;
        private int serial;

        private Child() throws Exception {
            directory = Files.createDirectory(root.resolve("website-worker-" + UUID.randomUUID()));
            ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java.exe").toString(),
                    "-Duser.timezone=UTC", "-cp", System.getProperty("java.class.path"), WebsiteMultiProcessVerification.class.getName(), "worker");
            builder.environment().put("WEBSITE_LOAD_WORKER_DIR", directory.toString());
            builder.redirectOutput(directory.resolve("worker.log").toFile());
            builder.redirectErrorStream(true);
            process = builder.start();
            input = new PrintWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8), true);
            try {
                Path ready = directory.resolve("ready.json");
                awaitFile(ready, process, 180);
                JsonNode state = json.readTree(Files.readString(ready));
                pid = state.path("pid").asLong();
                require(pid == process.pid() && state.path("port").asInt() != 8080, "Owned worker identity mismatch");
                origin = "http://127.0.0.1:" + state.path("port").asInt();
            } catch (Exception failure) {
                process.destroy();
                require(process.waitFor(30, TimeUnit.SECONDS), "Failed worker did not stop");
                throw failure;
            }
        }

        private void command(Instant now) throws Exception {
            int id = ++serial;
            input.println(json.writeValueAsString(Map.of("id", id, "time", now.toString())));
            awaitFile(directory.resolve("ack-" + id), process, 20);
        }

        @Override
        public void close() throws Exception {
            input.close();
            if (!process.waitFor(45, TimeUnit.SECONDS)) {
                process.destroy();
                require(process.waitFor(30, TimeUnit.SECONDS), "Owned worker did not stop");
                throw new CheckFailure("Owned worker required forced cleanup");
            }
            require(process.exitValue() == 0, "Owned worker failed");
        }
    }

    private static void awaitFile(Path file, Process process, int seconds) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        try (WatchService watcher = file.getFileSystem().newWatchService()) {
            file.getParent().register(watcher, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            while (!Files.exists(file)) {
                require(process.isAlive(), "Owned worker exited before readiness");
                long left = until - System.nanoTime();
                require(left > 0, "Owned worker coordination timeout");
                var key = watcher.poll(Math.min(left, TimeUnit.SECONDS.toNanos(1)), TimeUnit.NANOSECONDS);
                if (key != null) {
                    key.pollEvents();
                    key.reset();
                }
            }
        }
    }

    private static void worker(ConfigurableApplicationContext context, Path root) throws Exception {
        Path directory = Path.of(System.getenv("WEBSITE_LOAD_WORKER_DIR")).toRealPath();
        require(directory.getParent().equals(root) && directory.getFileName().toString().startsWith("website-worker-"), "Owned worker directory required");
        ObjectMapper json = context.getBean(ObjectMapper.class);
        int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        Path ready = directory.resolve("ready.tmp");
        Files.writeString(ready, json.writeValueAsString(Map.of("pid", ProcessHandle.current().pid(), "port", port)));
        Files.move(ready, directory.resolve("ready.json"));
        try (BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = input.readLine()) != null) {
                JsonNode command = json.readTree(line);
                Instant now = Instant.parse(command.path("time").asText());
                LoadClock clock = context.getBean(LoadClock.class);
                require(!now.isBefore(clock.now()), "Test clock must remain monotonic");
                clock.time = now;
                Files.writeString(directory.resolve("ack-" + command.path("id").asInt()), "OK");
            }
        }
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

    private record Site(long id, String slug, String web, String guest) { }

    private interface Call {
        Result run(int index) throws Exception;
    }

    private static final class CheckFailure extends AssertionError {
        private CheckFailure(String message) {
            super(message);
        }
    }

    public static final class LoadClock extends WebsiteSharingClock {
        private volatile Instant time = Instant.parse(System.getenv("WEBSITE_LOAD_CLOCK"));
        @Override
        public Instant now() {
            return time;
        }
    }

    public static final class Probe {
        private volatile String slug;
        private boolean after;
        private CountDownLatch arrived = new CountDownLatch(1);
        private CountDownLatch release = new CountDownLatch(1);

        private void arm(String slug, boolean after) {
            this.after = after;
            arrived = new CountDownLatch(1);
            release = new CountDownLatch(1);
            this.slug = slug;
        }

        private void boundary() throws Exception {
            arrived.countDown();
            require(release.await(30, TimeUnit.SECONDS), "Read release timeout");
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Providers {
        @Bean
        @Primary
        MailService websiteLoadMail() {
            return mock(MailService.class);
        }

        @Bean
        @Primary
        TwilioVerifyClient websiteLoadTwilio() {
            return mock(TwilioVerifyClient.class);
        }

        @Bean
        @Primary
        GoongMapsService websiteLoadGoong() {
            return mock(GoongMapsService.class);
        }

        @Bean
        @Primary
        StorageService websiteLoadStorage() {
            return mock(StorageService.class);
        }

        @Bean
        @Primary
        EvidenceFileStorage websiteLoadEvidence() {
            return mock(EvidenceFileStorage.class);
        }

        @Bean
        @Primary
        LoadClock websiteLoadClock() {
            return new LoadClock();
        }

        @Bean
        Probe websiteLoadProbe() {
            return new Probe();
        }

        @Bean
        @Primary
        WebsiteSharingPolicy websiteLoadPolicy() {
            byte[] key = Base64.getDecoder().decode(System.getenv("WEBSITE_LOAD_KEY"));
            require(key.length >= 32, "Independent test key required");
            WebsiteSharingPolicy policy = mock(WebsiteSharingPolicy.class);
            doAnswer(call -> key.clone()).when(policy).limiterSecret();
            return policy;
        }

        @Bean
        @Primary
        ClanWebsiteRepository websiteLoadRepository(@Qualifier("clanWebsiteRepository") ClanWebsiteRepository actual, Probe probe) {
            ClanWebsiteRepository wrapper = mock(ClanWebsiteRepository.class, delegatesTo(actual));
            doAnswer(call -> {
                boolean armed = call.getArgument(0).equals(probe.slug);
                if (armed && !probe.after) {
                    probe.boundary();
                }
                Object result = actual.guest(call.getArgument(0), call.getArgument(1), call.getArgument(2), call.getArgument(3));
                if (armed && probe.after) {
                    probe.boundary();
                }
                return result;
            }).when(wrapper).guest(anyString(), anyString(), any(Instant.class), anyBoolean());
            return wrapper;
        }
    }
}
