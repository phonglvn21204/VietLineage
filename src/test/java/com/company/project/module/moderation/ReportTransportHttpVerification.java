package com.company.project.module.moderation;

import com.company.project.VietLineageApplication;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.donation.support.DonationBankPolicy;
import com.company.project.module.donation.support.DonationProofStore;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaPolicy;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.website.support.UnapprovedWebsiteSharingPolicy;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonParser;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static com.company.project.module.moderation.ReportHttpRuntime.require;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;

/** Explicit opt-in only: real curl/Tomcat/PostgreSQL16 with fake data and mocked providers. */
public final class ReportTransportHttpVerification {
    private final ConfigurableApplicationContext context;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final Path output;
    private final int port;
    private final List<Map<String, Object>> cases = new ArrayList<>();
    private int curlRequests;
    private int wireRequests;
    private long clan;
    private long tree;
    private Account owner;

    private ReportTransportHttpVerification(ConfigurableApplicationContext context, Path output) {
        this.context = context;
        this.output = output;
        jdbc = context.getBean(JdbcTemplate.class);
        json = context.getBean(ObjectMapper.class);
        port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        require(port > 0 && port != 8080, "Owned ephemeral backend required");
    }

    public static void main(String[] args) {
        try {
            require("true".equals(System.getenv("REPORT_TRANSPORT_E2E")), "Transport opt-in required");
            ReportHttpRuntime.Target target = ReportHttpRuntime.beforeSpring(System.getenv("DB_URL"));
            String profiles = "true".equals(System.getenv("DB_BASELINE_VERIFY")) ? "postgres,postgres-fresh-upgrade" : "postgres";
            try (ConfigurableApplicationContext context = new SpringApplicationBuilder(VietLineageApplication.class,
                    ReportHttpE2EVerification.Providers.class, SyntheticReportPolicyConfiguration.class,
                    SyntheticReportQuotaConfiguration.class, TransportConfiguration.class).run(
                    "--spring.profiles.active=" + profiles, "--spring.datasource.url=" + target.url(),
                    "--spring.datasource.username=" + target.user(), "--spring.datasource.password=",
                    "--spring.jpa.hibernate.ddl-auto=validate", "--spring.flyway.enabled=true", "--spring.flyway.baseline-on-migrate=false",
                    "--server.address=127.0.0.1", "--server.port=0", "--server.forward-headers-strategy=NONE",
                    "--server.max-http-request-header-size=16KB",
                    "--server.compression.enabled=false", "--spring.datasource.hikari.minimum-idle=0",
                    "--app.event-reminders.enabled=false", "--management.health.mail.enabled=false",
                    "--logging.level.root=WARN", "--logging.level.com.company.project=WARN",
                    "--logging.level.org.springframework.boot.autoconfigure.security=ERROR")) {
                ReportHttpRuntime.attest(target, context.getBean(DataSource.class));
                var server = (TomcatWebServer) ((ServletWebServerApplicationContext) context).getWebServer();
                var protocol = (ReportTestProtocol) server.getTomcat().getConnector().getProtocolHandler();
                require(protocol.getAddress().isLoopbackAddress() && protocol.getMaxHttpRequestHeaderSize() == 16384
                        && protocol.getMaxHeaderCount() == 64, "Effective owned connector bounds mismatch");
                require(context.getBean(WebsiteSharingPolicy.class) instanceof UnapprovedWebsiteSharingPolicy, "Sharing must remain closed");
                new ReportTransportHttpVerification(context, target.output()).run();
            }
        } catch (Throwable failure) {
            System.err.println("REPORT TRANSPORT FAIL " + failure.getClass().getSimpleName());
            for (StackTraceElement at : failure.getStackTrace()) {
                if (at.getClassName().equals(ReportTransportHttpVerification.class.getName())) {
                    System.err.println("REPORT TRANSPORT location=" + at.getLineNumber());
                    break;
                }
            }
            System.exit(1);
        }
    }

    private void run() throws Exception {
        Map<String, String> mailbox = new ConcurrentHashMap<>();
        doAnswer(call -> { mailbox.put(call.getArgument(0), call.getArgument(1)); return null; })
                .when(context.getBean(MailService.class)).sendEmailVerificationOtp(anyString(), anyString());
        owner = account(mailbox);
        Account first = account(mailbox);
        Account second = account(mailbox);
        Account third = account(mailbox);
        require(Set.of(owner.id, first.id, second.id, third.id).size() == 4, "Distinct HTTP principals required");
        clan = data(call(owner, "POST", "/api/v1/clans", bytes(Map.of("name", "Synthetic transport clan", "code", "RT-" + UUID.randomUUID())), 201)).path("id").asLong();
        for (Account actor : List.of(first, second, third)) {
            call(owner, "POST", "/api/v1/clans/" + clan + "/members", bytes(Map.of("userId", actor.id)), 201);
        }
        tree = data(call(owner, "POST", "/api/v1/family-trees", bytes(Map.of("clanId", clan, "name", "Synthetic transport tree")), 201)).path("id").asLong();
        context.getBean(SyntheticReportPolicyConfiguration.SyntheticPolicy.class).reset(third.id);
        var state = jdbc.queryForMap("select scope_epoch,initialized_at from report_quota_states where id=1");
        UUID epoch = UUID.fromString(state.get("scope_epoch").toString());
        var start = jdbc.queryForObject("select initialized_at from report_quota_states where id=1", Timestamp.class).toInstant();
        String fingerprint = "b".repeat(64);
        jdbc.update("update report_quota_states set mode='TEST_ONLY',profile_id=?,profile_fingerprint=?,coverage_started_at=? where id=1",
                ReportQuotaAdmission.PROFILE, fingerprint, Timestamp.from(start));
        var quota = context.getBean(SyntheticReportQuotaConfiguration.SyntheticQuotaPolicy.class);
        quota.binding = new ReportQuotaPolicy.Scope(epoch, UUID.randomUUID(), fingerprint, start, start);
        try {
            boundaryCases(first);
            responseAndExecution(second, third);
            wireCases(first);
            require(count("select count(*) from report_quota_permits") == 0, "Request permits leaked after actual completion");
            require(count("select count(*) from reports") == 3 && count("select count(*) from report_quota_charges") == 3,
                    "Transport changed case accounting");
            verifyNoInteractions(context.getBean(TwilioVerifyClient.class), context.getBean(GoongMapsService.class),
                    context.getBean(StorageService.class), context.getBean(EvidenceFileStorage.class),
                    context.getBean(DonationBankPolicy.class), context.getBean(DonationProofStore.class));
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("cases", cases.size());
            summary.put("curlRequests", curlRequests);
            summary.put("wireRequests", wireRequests);
            summary.put("failures", 0);
            summary.put("caseCharges", 3);
            summary.put("permitsAfterCompletion", 0);
            summary.put("testOnly", true);
            summary.put("realReportEnabled", false);
            Files.writeString(output.resolve("report-transport-summary.json"), json.writeValueAsString(summary), StandardCharsets.UTF_8);
            System.out.println("REPORT TRANSPORT SUMMARY " + json.writeValueAsString(summary));
        } finally {
            quota.binding = null;
            jdbc.update("update report_quota_states set mode='CLOSED' where id=1");
        }
    }

    private void boundaryCases(Account actor) throws Exception {
        byte[] body = bytes(newBody());
        JsonNode validation = call(actor, "POST", base(), padded(body, 32768), 400);
        require("REPORT_INVALID_INPUT".equals(validation.path("errorCode").asText()) && count("select count(*) from reports") == 0
                && count("select count(*) from report_quota_charges") == 0, "Raw String validation bypassed");
        pass("create-exact-32KiB-domain-validation", 400, "transport passed; existing raw String cap retained; no charge");
        long id = data(call(actor, "POST", base(), body, 201)).path("id").asLong();
        pass("valid-create-UTF8", 201, "case+charge committed");
        call(actor, "POST", base(), padded(body, 32769), 413);
        pass("create-plus-one", 413, "no extra case");
        String managed = base() + "/" + id;
        byte[] start = bytes(Map.of("expectedVersion", 0, "expectedTargetVersion", 0));
        call(owner, "POST", managed + "/start-review", padded(start, 4097), 413);
        pass("start-plus-one", 413, "no transition");
        call(owner, "POST", managed + "/start-review", padded(start, 4096), 200);
        pass("start-exact-4KiB", 200, "REVIEWING persisted");
        byte[] end = bytes(Map.of("expectedVersion", 1, "expectedTargetVersion", 0, "decision", "REJECTED", "outcomeCode", "INSUFFICIENT_INFORMATION", "note", "Synthetic note"));
        call(owner, "POST", managed + "/conclusion", padded(end, 16385), 413);
        pass("conclusion-plus-one", 413, "no transition");
        validation = call(owner, "POST", managed + "/conclusion", padded(end, 16384), 400);
        require("REPORT_INVALID_INPUT".equals(validation.path("errorCode").asText())
                && "REVIEWING".equals(jdbc.queryForObject("select status from reports where id=?", String.class, id)), "Conclusion raw validation bypassed");
        pass("conclusion-exact-16KiB-domain-validation", 400, "transport passed; raw String cap retained; no transition");
        call(owner, "POST", managed + "/conclusion", end, 200);
        require("REJECTED".equals(jdbc.queryForObject("select status from reports where id=?", String.class, id)), "Conclusion missing");
        pass("valid-conclusion", 200, "REJECTED persisted");
        call(actor, "POST", base(), new byte[]{(byte) 0xc3, (byte) 0x28}, 400);
        pass("malformed-UTF8", 400, "no case");
        Probe chunked = context.getBean(Probes.class).next(Mode.OBSERVE);
        call(actor, "POST", base(), padded(body, 32769), 413, List.of("Content-Type: application/json", "Transfer-Encoding: chunked"));
        require(chunked.finished.await(3, TimeUnit.SECONDS) && chunked.contentLength == -1
                && "chunked".equalsIgnoreCase(chunked.transferEncoding), "Unknown-length chunked body not observed");
        pass("chunked-unknown-length-plus-one", 413, "no case");
        call(actor, "POST", base(), body, 415, List.of("Content-Type: application/json", "Content-Encoding: gzip"));
        pass("compressed-rejected", 415, "no domain call");
        call(actor, "POST", base(), body, 415, List.of("Content-Type: application/json;charset=ISO-8859-1"));
        pass("non-UTF8-charset", 415, "no domain call");
        JsonNode own = data(call(actor, "GET", "/api/v1/reports/me/" + id, null, 200));
        require("Synthetic \u1ebf text".equals(own.at("/submittedContent/description").asText()), "UTF8 content changed");
        pass("UTF8-roundtrip", 200, "private projection intact");
        call(actor, "GET", "/api/v1/reports/me", bytes(Map.of("unexpected", true)), 400);
        pass("GET-body-rejected", 400, "no domain body");
        call(actor, "GET", "/api/v1/reports/me?" + "a".repeat(2049), null, 414);
        pass("query-byte-cap", 414, "no domain call");
        call(actor, "GET", "/api/v1/reports/" + "a".repeat(4096), null, 414);
        pass("URI-byte-cap", 414, "no domain call");
        require(count("select count(*) from reports") == 1 && count("select count(*) from report_quota_charges") == 1,
                "Rejected body affected case ledger");
    }

    private void responseAndExecution(Account second, Account third) throws Exception {
        Probes probes = context.getBean(Probes.class);
        byte[] body = bytes(newBody());
        Probe overflow = probes.next(Mode.OVERFLOW);
        call(second, "POST", base(), body, 500);
        require(overflow.finished.await(3, TimeUnit.SECONDS), "Overflow worker did not finish");
        require(count("select count(*) from report_quota_charges") == 2 && count("select count(*) from report_quota_permits") == 0,
                "Response failure reset committed charge or retained completed permit");
        pass("post-commit-response-overflow", 500, "bounded error; no partial201; charge retained");
        long committed = jdbc.queryForObject("select id from reports where reporter_id=?", Long.class, second.id);
        require(data(call(second, "POST", base(), body, 200)).path("id").asLong() == committed, "Overflow retry returned wrong case");
        require(count("select count(*) from report_quota_charges") == 2, "Replay charged case twice");
        pass("overflow-retry-idempotent", 200, "same committed case; no new charge");
        byte[] lateBody = bytes(newBody());
        Probe late = probes.next(Mode.HOLD_AFTER_DOMAIN);
        var client = Executors.newSingleThreadExecutor();
        long started = System.nanoTime();
        try {
            var result = client.submit(() -> call(third, "POST", base(), lateBody, 0));
            require(late.entered.await(5, TimeUnit.SECONDS), "Late worker not reached");
            require(count("select count(*) from report_quota_charges") == 3, "Case not committed before response stall");
            JsonNode reply = result.get(15, TimeUnit.SECONDS);
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            record("execution-client-close", 0, elapsed);
            require(elapsed >= 9000 && elapsed < 14000, "Execution deadline outside measured tolerance");
            require(reply.path("transportClosed").asBoolean() && late.finished.getCount() == 1,
                    "Execution deadline did not close client while worker retained");
            require(count("select count(*) from report_quota_permits") == 1, "Deadline freed active permit");
            pass("execution-10s-client-close", 0, "worker still live; case committed; permit retained");
        } finally {
            late.release.countDown();
            require(late.finished.await(5, TimeUnit.SECONDS), "Late worker failed to finish");
            client.shutdownNow();
            require(client.awaitTermination(5, TimeUnit.SECONDS), "Owned client failed to stop");
        }
        require(count("select count(*) from report_quota_permits") == 0, "Actual completion did not release permit");
        pass("actual-completion-release", 0, "permit released only after worker completion");
        committed = jdbc.queryForObject("select id from reports where reporter_id=?", Long.class, third.id);
        require(data(call(third, "POST", base(), lateBody, 200)).path("id").asLong() == committed, "Timeout retry returned wrong case");
        require(count("select count(*) from report_quota_charges") == 3, "Late retry charged twice");
        pass("timeout-retry-idempotent", 200, "committed case retained");
    }

    private void wireCases(Account actor) throws Exception {
        wire("oversized-content-length-no-drain", "POST " + base() + " HTTP/1.1\r\nHost: localhost\r\nContent-Type: application/json\r\nContent-Length: 32769\r\n\r\n", 413);
        wire("incomplete-large-chunk-no-drain", "POST " + base() + " HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer " + actor.token
                + "\r\nContent-Type: application/json\r\nTransfer-Encoding: chunked\r\n\r\n100000\r\n" + "a".repeat(32769), 413);
        wire("single-header-exact", "GET /api/v1/reports/me HTTP/1.1\r\nHost: localhost\r\nX: " + "a".repeat(8187) + "\r\nConnection: close\r\n\r\n", 401);
        wire("single-header-plus-one", "GET /api/v1/reports/me HTTP/1.1\r\nHost: localhost\r\nX: " + "a".repeat(8188) + "\r\nConnection: close\r\n\r\n", 431);
        StringBuilder headers = new StringBuilder("GET /api/v1/reports/me HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n");
        for (int i = 0; i < 62; i++) { headers.append("X-").append(i).append(": a\r\n"); }
        wire("header-count-64", headers + "\r\n", 401);
        wire("header-count-65", headers + "X-extra: a\r\n\r\n", 400);
        wire("combined-raw-header-budget", "GET /api/v1/reports/me HTTP/1.1\r\nHost: localhost\r\nX: " + "a".repeat(16384) + "\r\n\r\n", 400);
        slowBody(actor, false);
        slowBody(actor, true);
    }

    private void slowBody(Account actor, boolean drip) throws Exception {
        Probe probe = context.getBean(Probes.class).next(Mode.OBSERVE);
        long start = System.nanoTime();
        var sender = Executors.newSingleThreadScheduledExecutor();
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(8000);
            String headers = "POST " + base() + " HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer " + actor.token
                    + "\r\nContent-Type: application/json\r\nConnection: close\r\n"
                    + (drip ? "Transfer-Encoding: chunked\r\n\r\n1;extension=" : "Content-Length: 20\r\n\r\n");
            socket.getOutputStream().write(headers.getBytes(StandardCharsets.US_ASCII));
            if (drip) {
                sender.scheduleAtFixedRate(() -> {
                    try { socket.getOutputStream().write('a'); socket.getOutputStream().flush(); }
                    catch (Exception ignored) { /* The server deliberately closes the owned client. */ }
                }, 0, 400, TimeUnit.MILLISECONDS);
            }
            byte[] reply = socket.getInputStream().readAllBytes();
            wireRequests++;
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            int status = wireStatus(reply);
            record("slow-body-" + (drip ? "chunk-extension-absolute" : "idle"), status, elapsed);
            require(status == 0 || status == 408, "Slow body unexpectedly accepted");
            require(elapsed >= (drip ? 4000 : 1000) && elapsed < (drip ? 7500 : 5000), "Body deadline outside measured tolerance");
            require(probe.finished.await(3, TimeUnit.SECONDS), "Body worker not complete");
            require(count("select count(*) from report_quota_permits") == 0 && count("select count(*) from report_quota_charges") == 3,
                    "Slow body changed ledger or leaked permit");
            pass("slow-body-" + (drip ? "absolute" : "idle"), status, "domain not reached; no case; worker completed");
        } finally {
            sender.shutdownNow();
            require(sender.awaitTermination(5, TimeUnit.SECONDS), "Owned drip client failed to stop");
        }
    }

    private void wire(String label, String request, int expected) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            byte[] reply = socket.getInputStream().readAllBytes();
            wireRequests++;
            int actual = wireStatus(reply);
            record(label, actual, 0);
            require(actual == expected, "Wire HTTP status mismatch");
            pass(label, actual, "Tomcat/parser and normalized field guard");
        }
    }

    private static int wireStatus(byte[] reply) {
        String line = new String(reply, StandardCharsets.ISO_8859_1).split("\r\n", 2)[0];
        return line.matches("HTTP/1\\.[01] [0-9]{3}.*") ? Integer.parseInt(line.substring(9, 12)) : 0;
    }

    private Account account(Map<String, String> mailbox) throws Exception {
        String email = "transport-" + UUID.randomUUID() + "@example.test";
        String password = "Synthetic-" + UUID.randomUUID() + "-Aa1!";
        long id = data(call(null, "POST", "/api/v1/auth/register", bytes(Map.of("email", email, "password", password, "fullName", "Synthetic transport actor")), 201)).path("id").asLong();
        String otp = mailbox.remove(email);
        require(otp != null, "Mock OTP missing");
        call(null, "POST", "/api/v1/auth/verify-email", bytes(Map.of("email", email, "otp", otp)), 200);
        JsonNode login = data(call(null, "POST", "/api/v1/auth/login", bytes(Map.of("email", email, "password", password)), 200));
        require(login.at("/user/id").asLong() == id, "HTTP login identity mismatch");
        return new Account(id, login.path("accessToken").asText());
    }

    private Map<String, Object> newBody() throws Exception {
        long member = data(call(owner, "POST", "/api/v1/family-members", bytes(Map.of("familyTreeId", tree, "fullName", "Synthetic transport member")), 201)).path("id").asLong();
        return Map.of("requestId", UUID.randomUUID(), "target", Map.of("type", "FAMILY_MEMBER", "treeId", tree, "memberId", member),
                "reasonCode", "PROFILE_INACCURACY", "description", "Synthetic \u1ebf text", "concernsOwner", false);
    }

    private JsonNode call(Account actor, String method, String path, byte[] body, int expected) throws Exception {
        return call(actor, method, path, body, expected, body == null ? List.of() : List.of("Content-Type: application/json"));
    }

    private JsonNode call(Account actor, String method, String path, byte[] body, int expected, List<String> headers) throws Exception {
        Path directory = Files.createTempDirectory(output, "report-transport-curl-");
        Path response = directory.resolve("response.json");
        Path request = directory.resolve("request.json");
        Path responseHeaders = directory.resolve("headers.txt");
        Process curl = null;
        try {
            var command = new ArrayList<>(List.of("curl.exe", "-sS", "--noproxy", "*", "--connect-timeout", "5", "--max-time", "18",
                    "-X", method, "-o", response.toString(), "-D", responseHeaders.toString(), "-w", "%{http_code}", "--config", "-"));
            for (String header : headers) { command.addAll(List.of("-H", header)); }
            if (body != null) { Files.write(request, body); command.addAll(List.of("--data-binary", "@" + request)); }
            command.add("http://127.0.0.1:" + port + path);
            curl = new ProcessBuilder(command).start();
            try (var stdin = curl.getOutputStream()) {
                if (actor != null) {
                    require(actor.token.matches("[A-Za-z0-9_.-]+"), "Unsafe token encoding");
                    stdin.write(("header = \"Authorization: Bearer " + actor.token + "\"\n").getBytes(StandardCharsets.US_ASCII));
                }
            }
            require(curl.waitFor(22, TimeUnit.SECONDS), "Owned curl deadline exceeded");
            String measured = new String(curl.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).trim();
            int actual = measured.matches("[0-9]{3}") ? Integer.parseInt(measured) : -1;
            curlRequests++;
            record("curl", actual, 0);
            if (expected == 0) {
                require(actual == 0 && curl.exitValue() != 0, "Expected closed connection, not partial success");
                require(!Files.exists(response) || Files.size(response) == 0, "Deadline leaked partial response");
                return json.createObjectNode().put("transportClosed", true);
            }
            require(curl.exitValue() == 0 && actual == expected, "Unexpected measured curl status");
            byte[] content = Files.readAllBytes(response);
            require(content.length <= ReportTestTransport.RESPONSE_LIMIT, "Unbounded wire response");
            JsonNode parsed;
            try (JsonParser parser = json.createParser(content)) {
                parsed = json.readTree(parser);
                require(parser.nextToken() == null, "Trailing response data after bounded JSON");
            }
            require(parsed != null && parsed.isObject(), "Invalid bounded JSON envelope");
            if (path.contains("/reports")) {
                require(parsed.path("status").asInt() == actual, "Report JSON status mismatch");
                String h = Files.readString(responseHeaders).toLowerCase(Locale.ROOT);
                require(h.contains("cache-control: no-store") && h.contains("referrer-policy: no-referrer"), "Missing privacy headers");
                if (actual >= 400) { require(!parsed.has("data"), "Error leaked private data"); }
            }
            return parsed;
        } finally {
            if (curl != null && curl.isAlive()) { curl.destroyForcibly(); require(curl.waitFor(5, TimeUnit.SECONDS), "Owned curl not stopped"); }
            Files.deleteIfExists(request);
            Files.deleteIfExists(response);
            Files.deleteIfExists(responseHeaders);
            Files.deleteIfExists(directory);
        }
    }

    private void record(String label, int status, long milliseconds) throws Exception {
        Files.writeString(output.resolve("report-transport-status.log"), label + " HTTP=" + status + " elapsedMs=" + milliseconds + System.lineSeparator(),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private void pass(String name, int actual, String assertion) throws Exception {
        cases.add(Map.of("case", name, "actualHttp", actual, "assertion", assertion, "result", "PASS"));
        Files.writeString(output.resolve("report-transport-cases.json"), json.writeValueAsString(cases), StandardCharsets.UTF_8);
        System.out.println("REPORT TRANSPORT " + name + " HTTP=" + actual + " PASS");
    }

    private long count(String sql) { return jdbc.queryForObject(sql, Long.class); }
    private String base() { return "/api/v1/clans/" + clan + "/reports"; }
    private byte[] bytes(Object value) throws Exception { return json.writeValueAsBytes(value); }
    private static JsonNode data(JsonNode response) { return response.path("data"); }
    private static byte[] padded(byte[] body, int length) {
        byte[] padded = new byte[length];
        Arrays.fill(padded, (byte) ' ');
        System.arraycopy(body, 0, padded, 0, body.length);
        return padded;
    }

    private record Account(long id, String token) {
        @Override
        public String toString() { return "Synthetic transport account [REDACTED]"; }
    }

    enum Mode { OBSERVE, OVERFLOW, HOLD_AFTER_DOMAIN }

    static final class Probe {
        private final Mode mode;
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final CountDownLatch finished = new CountDownLatch(1);
        private long contentLength;
        private String transferEncoding;

        Probe(Mode mode) { this.mode = mode; }
    }

    static final class Probes {
        private static final String ATTRIBUTE = Probes.class.getName();
        private final AtomicReference<Probe> next = new AtomicReference<>();

        Probe next(Mode mode) {
            Probe probe = new Probe(mode);
            require(next.compareAndSet(null, probe), "Previous synthetic probe not consumed");
            return probe;
        }

        Filter observe() {
            return (request, response, chain) -> {
                Probe probe = ReportTestTransport.report((HttpServletRequest) request) ? next.getAndSet(null) : null;
                if (probe != null) {
                    request.setAttribute(ATTRIBUTE, probe);
                    probe.contentLength = request.getContentLengthLong();
                    probe.transferEncoding = ((HttpServletRequest) request).getHeader("Transfer-Encoding");
                }
                try { chain.doFilter(request, response); }
                finally { if (probe != null) { probe.finished.countDown(); } }
            };
        }

        Filter inject() {
            return (request, response, chain) -> {
                chain.doFilter(request, response);
                Probe probe = (Probe) request.getAttribute(ATTRIBUTE);
                if (probe == null) { return; }
                if (probe.mode == Mode.OVERFLOW) {
                    response.getOutputStream().write(new byte[ReportTestTransport.RESPONSE_LIMIT + 1]);
                } else if (probe.mode == Mode.HOLD_AFTER_DOMAIN) {
                    probe.entered.countDown();
                    try { require(probe.release.await(20, TimeUnit.SECONDS), "Synthetic stalled worker deadline"); }
                    catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new IllegalStateException("Synthetic worker interrupted"); }
                }
            };
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TransportConfiguration {
        @Bean
        WebServerFactoryCustomizer<TomcatServletWebServerFactory> reportTestConnector() {
            return factory -> factory.setProtocol(ReportTestProtocol.class.getName());
        }

        @Bean
        Probes reportTransportProbes() { return new Probes(); }

        @Bean
        FilterRegistrationBean<Filter> reportTransportObservation(Probes probes) { return registration("reportTestObservation", probes.observe(), Ordered.HIGHEST_PRECEDENCE + 25); }

        @Bean
        FilterRegistrationBean<Filter> reportTransportEnvelope() { return registration("reportTestEnvelope", new ReportTestTransport().envelope(), Ordered.HIGHEST_PRECEDENCE + 30); }

        @Bean
        FilterRegistrationBean<Filter> reportTransportBody() { return registration("reportTestBody", new ReportTestTransport().body(), 0); }

        @Bean
        FilterRegistrationBean<Filter> reportTransportInjection(Probes probes) { return registration("reportTestInjection", probes.inject(), 1); }

        private static FilterRegistrationBean<Filter> registration(String name, Filter filter, int order) {
            FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>(filter);
            registration.setName(name);
            registration.setOrder(order);
            registration.setAsyncSupported(false);
            return registration;
        }
    }
}
