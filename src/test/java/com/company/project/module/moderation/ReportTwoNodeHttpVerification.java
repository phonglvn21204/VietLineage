package com.company.project.module.moderation;

import com.company.project.VietLineageApplication;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.donation.support.DonationBankPolicy;
import com.company.project.module.donation.support.DonationProofStore;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaLedger;
import com.company.project.module.moderation.support.ReportQuotaPolicy;
import com.company.project.module.moderation.support.ReportQuotaTokens;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.website.support.UnapprovedWebsiteSharingPolicy;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.servlet.Filter;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.StandardWatchEventKinds;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.company.project.module.moderation.ReportHttpRuntime.require;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;

/** Opt-in test main: two real Tomcat JVMs, real curl/JWT and one owned PostgreSQL16 database. */
public final class ReportTwoNodeHttpVerification {
    private final ConfigurableApplicationContext context;
    private final ReportHttpRuntime.Target target;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final String first;
    private final ReportTwoNodeControl control;
    private final AtomicInteger requests = new AtomicInteger();
    private final List<String> privateMarkers = new ArrayList<>();
    private final List<Map<String, Object>> cases = new ArrayList<>();
    private Child child;
    private Account owner;
    private Account reporter;
    private Account other;
    private Account source;
    private Account outsider;
    private long clan;
    private long tree;
    private long secondClan;
    private long secondTree;
    private long firstReport;
    private ReportQuotaPolicy.Scope binding;

    private ReportTwoNodeHttpVerification(ConfigurableApplicationContext context, ReportHttpRuntime.Target target) {
        this.context = context;
        this.target = target;
        jdbc = context.getBean(JdbcTemplate.class);
        json = context.getBean(ObjectMapper.class);
        first = origin(context);
        control = context.getBean(ReportTwoNodeControl.class);
    }

    public static void main(String[] args) {
        try {
            require("true".equals(System.getenv("REPORT_TWO_NODE_E2E")), "Two-node opt-in required");
            var target = ReportHttpRuntime.beforeSpring(System.getenv("DB_URL"));
            try (ConfigurableApplicationContext context = start(target)) {
                if (args.length == 1 && "worker".equals(args[0])) {
                    worker(context, target);
                } else {
                    var test = new ReportTwoNodeHttpVerification(context, target);
                    try {
                        test.run();
                    } finally {
                        try {
                            if (test.child != null) {
                                test.child.close();
                            }
                        } finally {
                            context.getBean(SyntheticReportQuotaConfiguration.SyntheticQuotaPolicy.class).binding = null;
                            test.jdbc.update("update report_quota_states set mode='CLOSED' where id=1");
                        }
                    }
                }
                mocks(context);
            }
        } catch (Throwable failure) {
            System.err.println("REPORT TWO-NODE FAIL " + failure.getClass().getSimpleName());
            for (StackTraceElement at : failure.getStackTrace()) {
                if (at.getClassName().startsWith(ReportTwoNodeHttpVerification.class.getName())) {
                    System.err.println("REPORT TWO-NODE location=" + at.getLineNumber() + " method=" + at.getMethodName());
                    break;
                }
            }
            System.exit(1);
        }
    }

    private static ConfigurableApplicationContext start(ReportHttpRuntime.Target target) throws Exception {
        String profiles = "true".equals(System.getenv("DB_BASELINE_VERIFY")) ? "postgres,postgres-fresh-upgrade" : "postgres";
        ConfigurableApplicationContext context = new SpringApplicationBuilder(VietLineageApplication.class,
                ReportHttpE2EVerification.Providers.class, SyntheticReportPolicyConfiguration.class,
                SyntheticReportQuotaConfiguration.class, ReportTransportHttpVerification.TransportConfiguration.class,
                Coordination.class).run("--spring.profiles.active=" + profiles, "--spring.datasource.url=" + target.url(),
                "--spring.datasource.username=" + target.user(), "--spring.datasource.password=",
                "--spring.jpa.hibernate.ddl-auto=validate", "--spring.flyway.enabled=true", "--spring.flyway.baseline-on-migrate=false",
                "--server.address=127.0.0.1", "--server.port=0", "--server.forward-headers-strategy=NONE",
                "--server.max-http-request-header-size=16KB", "--server.compression.enabled=false",
                "--spring.datasource.hikari.minimum-idle=0", "--app.event-reminders.enabled=false",
                "--management.health.mail.enabled=false", "--logging.level.root=WARN", "--logging.level.com.company.project=WARN",
                "--logging.level.org.springframework.boot.autoconfigure.security=ERROR");
        try {
            ReportHttpRuntime.attest(target, context.getBean(DataSource.class));
            require(context.getBean(WebsiteSharingPolicy.class) instanceof UnapprovedWebsiteSharingPolicy, "Sharing must remain closed");
            var server = (TomcatWebServer) ((ServletWebServerApplicationContext) context).getWebServer();
            var protocol = (ReportTestProtocol) server.getTomcat().getConnector().getProtocolHandler();
            require(protocol.getAddress().isLoopbackAddress() && protocol.getMaxHttpRequestHeaderSize() == 16384,
                    "Effective owned connector mismatch");
            origin(context);
            return context;
        } catch (Throwable failure) {
            context.close();
            throw failure;
        }
    }

    private void run() throws Exception {
        child = new Child();
        Map<String, String> mailbox = new ConcurrentHashMap<>();
        doAnswer(call -> { mailbox.put(call.getArgument(0), call.getArgument(1)); return null; })
                .when(context.getBean(MailService.class)).sendEmailVerificationOtp(anyString(), anyString());
        owner = account(mailbox);
        reporter = account(mailbox);
        other = account(mailbox);
        source = account(mailbox);
        outsider = account(mailbox);
        require(Set.of(owner.id, reporter.id, other.id, source.id, outsider.id).size() == 5, "Distinct verified users required");
        for (Account actor : List.of(owner, reporter, other, source, outsider)) {
            require(data(call(child.url, actor, "GET", "/api/v1/users/me", null, 200)).path("id").asLong() == actor.id,
                    "Cross-JVM verified JWT principal mismatch");
        }
        pass("verified-login-and-cross-node-JWT", "five distinct HTTP users; two real JVMs/ports");
        clan = createClan();
        secondClan = createClan();
        for (long id : List.of(clan, secondClan)) {
            for (Account member : List.of(reporter, other, source)) {
                call(first, owner, "POST", "/api/v1/clans/" + id + "/members", Map.of("userId", member.id), 201);
            }
        }
        tree = createTree(clan);
        secondTree = createTree(secondClan);
        var state = jdbc.queryForMap("select scope_epoch,initialized_at from report_quota_states where id=1");
        Instant start = ((Timestamp) state.get("initialized_at")).toInstant();
        jdbc.update("update report_quota_states set mode='TEST_ONLY',profile_id=?,profile_fingerprint=?,coverage_started_at=? where id=1",
                ReportQuotaAdmission.PROFILE, "c".repeat(64), Timestamp.from(start));
        binding = new ReportQuotaPolicy.Scope(UUID.fromString(state.get("scope_epoch").toString()), UUID.randomUUID(), "c".repeat(64), start, start);
        context.getBean(SyntheticReportPolicyConfiguration.SyntheticPolicy.class).reset(source.id);
        context.getBean(SyntheticReportQuotaConfiguration.SyntheticQuotaPolicy.class).binding = binding;
        child.enable();
        sharedGlobal();
        sharedUser();
        hourly();
        restart();
        ready(reporter, true, 1);
        call(child.url, reporter, "POST", base(secondClan), body(secondTree), 201);
        require(number("select count(*) from report_quota_charges where actor_id=? and clan_id=?", reporter.id, secondClan) == 1,
                "Actor-clan quota incorrectly blocked another clan");
        pass("hourly-limit-is-scoped-by-clan", "full first clan; one committed case in second clan");
        replayAndFailures();
        acl();
        settled(0);
        require(number("select count(*) from reports") == 9 && number("select count(*) from report_quota_charges") == 9
                && number("select count(*) from report_histories where context_sealed") == 17
                && number("select count(*) from audit_logs where action like 'REPORT_%'") == 17, "Final case/charge/history/audit invariant");
        jdbc.update("update report_quota_states set mode='CLOSED' where id=1");
        for (String url : List.of(first, child.url)) {
            call(url, reporter, "GET", "/api/v1/reports/me", null, 503);
        }
        require(number("select count(*) from report_quota_charges") == 9, "Closed store changed committed usage");
        settled(0);
        pass("closed-store-no-node-local-fallback", "both nodes503; committed usage retained");
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("cases", cases.size());
        summary.put("curlRequests", requests.get());
        summary.put("processes", 2);
        summary.put("failures", 0);
        summary.put("caseCharges", 9);
        summary.put("permits", 0);
        summary.put("realReportEnabled", false);
        summary.put("legacy", !"true".equals(System.getenv("DB_BASELINE_VERIFY")));
        Files.writeString(target.output().resolve("report-two-node-summary.json"), json.writeValueAsString(summary), StandardCharsets.UTF_8);
        System.out.println("REPORT TWO-NODE SUMMARY " + json.writeValueAsString(summary));
    }

    private void sharedGlobal() throws Exception {
        Set<Long> actors = Set.of(owner.id, reporter.id, other.id, source.id);
        ready(null, false, 17);
        for (Account actor : List.of(owner, reporter, other, source)) {
            credit("USER_READ", actor.id, 60, 10, 4);
        }
        control.arm("HOLD", actors, 8);
        child.arm("HOLD", actors, 8);
        var pool = Executors.newFixedThreadPool(16);
        List<Future<JsonNode>> clients = new ArrayList<>();
        try {
            for (Account actor : List.of(owner, reporter, other, source)) {
                for (int i = 0; i < 4; i++) {
                    String url = i % 2 == 0 ? first : child.url;
                    clients.add(pool.submit(() -> call(url, actor, "GET", "/api/v1/reports/me", null, 200)));
                }
            }
            entered();
            require(number("select count(*) from report_quota_permits") == 16
                    && number("select count(distinct instance_id) from report_quota_permits") == 2,
                    "Global permits not shared by two JVMs");
            for (long actor : actors) {
                require(number("select count(*) from report_quota_permits where actor_id=?", actor) == 4, "JWT permit actor mismatch");
            }
            call(child.url, outsider, "GET", "/api/v1/reports/me", null, 429);
            require(number("select count(*) from report_quota_buckets where kind='USER_READ' and subject_id=?", outsider.id) == 0,
                    "Global rejection reached principal bind");
            release();
            for (var client : clients) {
                require(data(client.get(20, TimeUnit.SECONDS)).path("content").isArray()
                        && data(client.get()).path("totalElements").asLong() == 0, "Wrong own-list projection");
            }
            settled(0);
        } finally {
            release();
            pool.shutdownNow();
            require(pool.awaitTermination(25, TimeUnit.SECONDS), "Owned HTTP clients did not stop");
        }
        pass("shared-sixteen-global-inflight", "16held/two instances; seventeenth429 before principal bind; completion0");
    }

    private void sharedUser() throws Exception {
        ready(reporter, false, 5);
        control.arm("HOLD", Set.of(reporter.id), 2);
        child.arm("HOLD", Set.of(reporter.id), 2);
        var pool = Executors.newFixedThreadPool(4);
        List<Future<JsonNode>> clients = new ArrayList<>();
        try {
            for (int i = 0; i < 4; i++) {
                String url = i % 2 == 0 ? first : child.url;
                clients.add(pool.submit(() -> call(url, reporter, "GET", "/api/v1/reports/me", null, 200)));
            }
            entered();
            require(number("select count(*) from report_quota_permits where actor_id=?", reporter.id) == 4, "Shared actor slots mismatch");
            call(first, reporter, "GET", "/api/v1/reports/me", null, 429);
            call(child.url, other, "GET", "/api/v1/reports/me", null, 200);
            settled(4);
            release();
            for (var client : clients) {
                require(data(client.get(20, TimeUnit.SECONDS)).path("totalElements").asLong() == 0, "Cross-user own-list mismatch");
            }
            settled(0);
        } finally {
            release();
            pool.shutdownNow();
            require(pool.awaitTermination(25, TimeUnit.SECONDS), "Owned user-slot clients did not stop");
        }
        pass("shared-four-user-inflight", "fifth429; different user200; no early release of four held requests");
    }

    private void hourly() throws Exception {
        for (int i = 0; i < 4; i++) {
            ready(reporter, true, 1);
            long id = data(call(i % 2 == 0 ? first : child.url, reporter, "POST", base(clan), body(tree), 201)).path("id").asLong();
            if (i == 0) {
                firstReport = id;
            }
            ready(owner, true, 1);
            call(child.url, owner, "POST", base(clan) + "/" + id + "/start-review", Map.of("expectedVersion", 0, "expectedTargetVersion", 0), 200);
            ready(owner, true, 1);
            call(first, owner, "POST", base(clan) + "/" + id + "/conclusion", Map.of("expectedVersion", 1,
                    "expectedTargetVersion", 0, "decision", "REJECTED", "outcomeCode", "INSUFFICIENT_INFORMATION", "note", "Synthetic review"), 200);
        }
        Map<String, Object> a = body(tree);
        Map<String, Object> b = body(tree);
        ready(reporter, true, 2);
        control.arm("HOLD", Set.of(reporter.id), 1);
        child.arm("HOLD", Set.of(reporter.id), 1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var one = pool.submit(() -> call(first, reporter, "POST", base(clan), a, -1));
            var two = pool.submit(() -> call(child.url, reporter, "POST", base(clan), b, -1));
            entered();
            release();
            List<Integer> statuses = List.of(one.get(20, TimeUnit.SECONDS).path("status").asInt(), two.get(20, TimeUnit.SECONDS).path("status").asInt());
            require(new HashSet<>(statuses).equals(Set.of(201, 429)), "Hourly slot did not have exactly one winner");
        } finally {
            release();
            pool.shutdownNow();
            require(pool.awaitTermination(25, TimeUnit.SECONDS), "Owned case race did not stop");
        }
        settled(0);
        require(number("select count(*) from report_quota_charges where actor_id=? and clan_id=?", reporter.id, clan) == 5
                && number("select count(*) from reports where reporter_id=? and status='REJECTED'", reporter.id) == 4,
                "Terminal cases reset rolling quota");
        pass("last-hourly-slot-different-targets-two-nodes", "both authenticated writes reached domain; one201/one429; 5charges");
    }

    private void restart() throws Exception {
        settled(0);
        var buckets = jdbc.queryForList("select * from report_quota_buckets order by kind,subject_id");
        long previous = child.process.pid();
        UUID oldInstance = child.instance;
        child.close();
        child = new Child();
        child.enable();
        require(child.process.pid() != previous && !child.instance.equals(oldInstance), "Worker was not truly restarted");
        require(buckets.equals(jdbc.queryForList("select * from report_quota_buckets order by kind,subject_id")), "Startup reset durable attempt rows");
        require(data(call(child.url, reporter, "GET", "/api/v1/users/me", null, 200)).path("id").asLong() == reporter.id,
                "Restart invalidated verified JWT identity");
        Map<String, Object> body = body(tree);
        ready(reporter, true, 1);
        child.arm("OBSERVE", Set.of(reporter.id), 1);
        call(child.url, reporter, "POST", base(clan), body, 429);
        child.command(Map.of("action", "ENTERED"));
        require(number("select count(*) from report_quota_charges where actor_id=? and clan_id=?", reporter.id, clan) == 5,
                "Restart reset committed hourly usage");
        settled(0);
        pass("clean-restart-keeps-JWT-buckets-and-case-usage", "new JVM/instance; rows unchanged before request; domain429 after principal bind");
    }

    private void replayAndFailures() throws Exception {
        Map<String, Object> body = body(tree);
        ready(other, true, 2);
        control.arm("HOLD", Set.of(other.id), 1);
        child.arm("HOLD", Set.of(other.id), 1);
        var pool = Executors.newFixedThreadPool(2);
        long id;
        try {
            var one = pool.submit(() -> call(first, other, "POST", base(clan), body, -1));
            var two = pool.submit(() -> call(child.url, other, "POST", base(clan), body, -1));
            entered();
            release();
            JsonNode a = one.get(20, TimeUnit.SECONDS);
            JsonNode b = two.get(20, TimeUnit.SECONDS);
            require(new HashSet<>(List.of(a.path("status").asInt(), b.path("status").asInt())).equals(Set.of(200, 201))
                    && data(a).path("id").asLong() == data(b).path("id").asLong(), "Cross-node replay not atomic");
            id = data(a).path("id").asLong();
        } finally {
            release();
            pool.shutdownNow();
            require(pool.awaitTermination(25, TimeUnit.SECONDS), "Owned replay clients did not stop");
        }
        settled(0);
        require(number("select count(*) from report_quota_charges where report_id=?", id) == 1, "Replay double charged");
        pass("concurrent-cross-node-replay", "one201/one200; same id; one charge");
        Map<String, Object> mismatch = new LinkedHashMap<>(body);
        mismatch.put("description", "Different synthetic payload");
        ready(other, true, 1);
        call(child.url, other, "POST", base(clan), mismatch, 409);
        pass("cross-node-binding-mismatch", "409; committed receipt not overwritten");

        Map<String, Object> rollback = body(tree);
        ready(other, true, 1);
        long before = number("select count(*) from reports");
        long history = number("select count(*) from report_histories");
        long audit = number("select count(*) from audit_logs where action like 'REPORT_%'");
        var attemptBefore = jdbc.queryForMap("select credit_units,refilled_at,last_attempt_at from report_quota_buckets where kind='USER_WRITE' and subject_id=?", other.id);
        child.command(Map.of("action", "ROLLBACK", "actor", other.id));
        call(child.url, other, "POST", base(clan), rollback, 500);
        require(number("select count(*) from reports") == before && number("select count(*) from report_quota_charges") == before
                && number("select count(*) from report_histories") == history
                && number("select count(*) from audit_logs where action like 'REPORT_%'") == audit, "After-charge fault did not roll back case transaction");
        var attemptAfter = jdbc.queryForMap("select credit_units,refilled_at,last_attempt_at from report_quota_buckets where kind='USER_WRITE' and subject_id=?", other.id);
        Instant chargedAt = ((Timestamp) attemptAfter.get("refilled_at")).toInstant();
        long expectedCredit = ReportQuotaTokens.refill(((Number) attemptBefore.get("credit_units")).longValue(), 20, 5,
                ((Timestamp) attemptBefore.get("refilled_at")).toInstant(), chargedAt) - ReportQuotaTokens.TOKEN_UNITS;
        require(((Number) attemptAfter.get("credit_units")).longValue() == expectedCredit
                && ((Timestamp) attemptAfter.get("last_attempt_at")).after((Timestamp) attemptBefore.get("last_attempt_at")),
                "Domain rollback lost independent attempt debit");
        ready(other, true, 1);
        call(first, other, "POST", base(clan), rollback, 201);
        require(number("select count(*) from report_quota_charges") == before + 1, "Rollback retry did not charge once");
        pass("after-charge-rollback-and-other-node-retry", "500 commits no case/history/charge; retry201 adds one");

        Map<String, Object> overflow = body(tree);
        ready(other, true, 1);
        child.arm("OVERFLOW", Set.of(other.id), 1);
        call(child.url, other, "POST", base(clan), overflow, 500);
        child.command(Map.of("action", "FINISHED"));
        long committed = jdbc.queryForObject("select id from reports where reporter_id=? order by id desc limit 1", Long.class, other.id);
        long charges = number("select count(*) from report_quota_charges");
        ready(other, true, 1);
        require(data(call(first, other, "POST", base(clan), overflow, 200)).path("id").asLong() == committed
                && number("select count(*) from report_quota_charges") == charges, "Post-commit failure lost/doubled charge");
        pass("post-commit-response-failure-cross-node-retry", "500 after commit; retry200 same case/+0charge even with three open cases");
    }

    private void acl() throws Exception {
        for (String url : List.of(first, child.url)) {
            ready(null, false, 1);
            call(url, null, "GET", "/api/v1/reports/me", null, 401);
            ready(null, false, 1);
            call(url, new Account(-1, "invalid"), "GET", "/api/v1/reports/me", null, 401);
            ready(reporter, false, 1);
            call(url, reporter, "GET", base(clan), null, 403);
            ready(outsider, false, 1);
            call(url, outsider, "GET", base(clan), null, 403);
            ready(other, false, 1);
            call(url, other, "GET", "/api/v1/reports/me/" + firstReport, null, 404);
            ready(reporter, false, 1);
            JsonNode own = call(url, reporter, "GET", "/api/v1/reports/me", null, 200, "X-User-Id: " + owner.id);
            require(data(own).path("totalElements").asLong() == 6, "Client actor header changed authenticated identity");
            ready(owner, false, 1);
            require(data(call(url, owner, "GET", "/api/v1/reports/me", null, 200)).path("totalElements").asLong() == 0,
                    "Owner own-list leaked another user's reports");
        }
        pass("auth-ACL-and-principal-isolation-both-nodes", "401/403/404 and own-list200; no private error data; forged actor header ignored");
    }

    private Account account(Map<String, String> mailbox) throws Exception {
        String email = "report-two-node-" + UUID.randomUUID() + "@example.test";
        String password = "Synthetic-" + UUID.randomUUID() + "-Aa1!";
        privateMarkers.add(email);
        privateMarkers.add(password);
        long id = data(call(first, null, "POST", "/api/v1/auth/register",
                Map.of("email", email, "password", password, "fullName", "Synthetic two-node actor"), 201)).path("id").asLong();
        call(first, null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 403);
        String otp = mailbox.remove(email);
        require(otp != null, "Mock verification OTP missing");
        call(first, null, "POST", "/api/v1/auth/verify-email", Map.of("email", email, "otp", otp), 200);
        JsonNode login = data(call(first, null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 200));
        require(login.at("/user/id").asLong() == id && !login.path("accessToken").asText().isBlank(), "Login principal mismatch");
        return new Account(id, login.path("accessToken").asText());
    }

    private long createClan() throws Exception {
        return data(call(first, owner, "POST", "/api/v1/clans", Map.of("name", "Synthetic two-node clan", "code", "RN-" + UUID.randomUUID()), 201)).path("id").asLong();
    }

    private long createTree(long id) throws Exception {
        return data(call(first, owner, "POST", "/api/v1/family-trees", Map.of("clanId", id, "name", "Synthetic two-node tree"), 201)).path("id").asLong();
    }

    private Map<String, Object> body(long treeId) throws Exception {
        long member = data(call(first, owner, "POST", "/api/v1/family-members", Map.of("familyTreeId", treeId, "fullName", "Synthetic two-node member"), 201)).path("id").asLong();
        String description = "Synthetic-private-" + UUID.randomUUID();
        privateMarkers.add(description);
        return Map.of("requestId", UUID.randomUUID(), "target", Map.of("type", "FAMILY_MEMBER", "treeId", treeId, "memberId", member),
                "reasonCode", "PROFILE_INACCURACY", "description", description, "concernsOwner", false);
    }

    private void ready(Account actor, boolean write, int tokens) throws Exception {
        credit("GLOBAL", 0, 600, 60, tokens);
        credit("LOOPBACK_PEER", 0, 300, 30, tokens);
        if (actor != null) {
            credit(write ? "USER_WRITE" : "USER_READ", actor.id, write ? 20 : 60, write ? 5 : 10, tokens);
        }
    }

    private void credit(String kind, long subject, int rate, int burst, int tokens) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(35);
        var timer = Executors.newSingleThreadScheduledExecutor();
        try {
            while (true) {
                List<Long> available = jdbc.query("select credit_units,refilled_at,clock_timestamp() from report_quota_buckets where kind=? and subject_id=?",
                        (row, n) -> ReportQuotaTokens.refill(row.getLong(1), rate, burst, row.getTimestamp(2).toInstant(), row.getTimestamp(3).toInstant()), kind, subject);
                long credit = available.isEmpty() ? burst * ReportQuotaTokens.TOKEN_UNITS : available.get(0);
                long missing = tokens * ReportQuotaTokens.TOKEN_UNITS - credit;
                if (missing <= 0) {
                    return;
                }
                long millis = Math.max(1, (missing * 60000 + rate * ReportQuotaTokens.TOKEN_UNITS - 1) / (rate * ReportQuotaTokens.TOKEN_UNITS));
                require(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis) < deadline, "Native rate refill deadline");
                timer.schedule(() -> { }, millis, TimeUnit.MILLISECONDS).get(35, TimeUnit.SECONDS);
            }
        } finally {
            timer.shutdownNow();
            require(timer.awaitTermination(5, TimeUnit.SECONDS), "Owned refill timer did not stop");
        }
    }

    private void entered() throws Exception {
        require(control.current().entered.await(5, TimeUnit.SECONDS), "First-node requests never reached verified gate");
        child.command(Map.of("action", "ENTERED"));
    }

    private void release() throws Exception {
        control.current().release.countDown();
        child.command(Map.of("action", "RELEASE"));
    }

    private void settled(long permits) {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (number("select count(*) from report_quota_permits") != permits && System.nanoTime() < until) {
            // Observe actual completion, not a timer-based permit release.
        }
        require(number("select count(*) from report_quota_permits") == permits, "Unexpected retained/completed permits");
    }

    private JsonNode call(String url, Account actor, String method, String path, Object body, int expected, String... extra) throws Exception {
        Path dir = Files.createTempDirectory(target.output(), "report-two-node-curl-");
        Path response = dir.resolve("response.json");
        Path request = dir.resolve("request.json");
        Path headers = dir.resolve("headers.txt");
        Process curl = null;
        int actual = -1;
        try {
            List<String> args = new ArrayList<>(List.of("curl.exe", "-sS", "--noproxy", "*", "--connect-timeout", "5", "--max-time", "18",
                    "--max-filesize", "1048576", "-X", method, "-o", response.toString(), "-D", headers.toString(), "-w", "%{http_code}", "--config", "-"));
            if (body != null) {
                Files.write(request, json.writeValueAsBytes(body));
                args.addAll(List.of("-H", "Content-Type: application/json", "--data-binary", "@" + request));
            }
            args.add(url + path);
            curl = new ProcessBuilder(args).start();
            try (var stdin = curl.getOutputStream()) {
                if (actor != null) {
                    require(actor.token.matches("[A-Za-z0-9_.-]+"), "Unsafe test token encoding");
                    stdin.write(("header = \"Authorization: Bearer " + actor.token + "\"\n").getBytes(StandardCharsets.US_ASCII));
                }
                for (String header : extra) {
                    require(header.matches("X-User-Id: [0-9]+"), "Unsupported test header");
                    stdin.write(("header = \"" + header + "\"\n").getBytes(StandardCharsets.US_ASCII));
                }
            }
            require(curl.waitFor(22, TimeUnit.SECONDS), "Owned curl deadline");
            String status = new String(curl.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).trim();
            actual = status.matches("[0-9]{3}") ? Integer.parseInt(status) : -1;
            requests.incrementAndGet();
            synchronized (this) {
                Files.writeString(target.output().resolve("report-two-node-status.log"), method + " " + (path.contains("/reports") ? "REPORT" : "SETUP")
                        + " HTTP=" + actual + " expected=" + expected + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
            require(curl.exitValue() == 0 && (expected < 0 || actual == expected), "Measured curl status mismatch");
            JsonNode parsed;
            try (JsonParser parser = json.createParser(Files.readAllBytes(response))) {
                parsed = json.readTree(parser);
                require(parsed != null && parsed.isObject() && parser.nextToken() == null, "Invalid/trailing response JSON");
            }
            if (path.contains("/reports")) {
                require(parsed.path("status").asInt() == actual, "Report envelope/status mismatch");
                String h = Files.readString(headers).toLowerCase(Locale.ROOT);
                require(h.contains("cache-control: no-store") && h.contains("referrer-policy: no-referrer"), "Missing test transport privacy headers");
                if (actual >= 400) {
                    require(!parsed.has("data") && !parsed.has("submittedContent") && !parsed.has("contextActors"), "Error exposed private projection");
                    String text = parsed.toString();
                    require(privateMarkers.stream().noneMatch(text::contains), "Error exposed synthetic private marker");
                }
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
            Files.deleteIfExists(dir);
        }
    }

    private void pass(String name, String assertion) throws Exception {
        cases.add(Map.of("case", name, "assertion", assertion, "result", "PASS"));
        Files.writeString(target.output().resolve("report-two-node-cases.json"), json.writeValueAsString(cases), StandardCharsets.UTF_8);
        System.out.println("REPORT TWO-NODE PASS " + name);
    }

    private long number(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private static String base(long clan) {
        return "/api/v1/clans/" + clan + "/reports";
    }

    private static JsonNode data(JsonNode response) {
        return response.path("data");
    }

    private static String origin(ConfigurableApplicationContext context) {
        int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        require(port > 0 && port != 8080, "Owned ephemeral server required");
        return "http://127.0.0.1:" + port;
    }

    private static void mocks(ConfigurableApplicationContext context) {
        verifyNoInteractions(context.getBean(TwilioVerifyClient.class), context.getBean(GoongMapsService.class), context.getBean(StorageService.class),
                context.getBean(EvidenceFileStorage.class), context.getBean(DonationBankPolicy.class), context.getBean(DonationProofStore.class));
    }

    private record Account(long id, String token) {
        @Override
        public String toString() {
            return "Synthetic two-node account [REDACTED]";
        }
    }

    private final class Child implements AutoCloseable {
        private final Process process;
        private final PrintWriter input;
        private final Path directory;
        private final String url;
        private final UUID instance;
        private int serial;
        private boolean closed;

        private Child() throws Exception {
            directory = Files.createDirectory(target.output().resolve("report-http2-worker-" + UUID.randomUUID()));
            ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java.exe").toString(), "-Duser.timezone=UTC",
                    "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true", "-cp", System.getProperty("java.class.path"),
                    ReportTwoNodeHttpVerification.class.getName(), "worker");
            builder.environment().put("REPORT_TWO_NODE_WORKER", directory.toString());
            builder.redirectErrorStream(true);
            builder.redirectOutput(directory.resolve("worker.log").toFile());
            process = builder.start();
            input = new PrintWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8), true);
            try {
                await(directory.resolve("ready.json"), process, 180);
                JsonNode ready = json.readTree(Files.readString(directory.resolve("ready.json")));
                require(ready.path("pid").asLong() == process.pid() && process.pid() != ProcessHandle.current().pid(), "Distinct owned JVM required");
                url = "http://127.0.0.1:" + ready.path("port").asInt();
                require(!url.equals(first) && ready.path("port").asInt() > 0 && ready.path("port").asInt() != 8080, "Distinct ephemeral ports required");
                instance = UUID.fromString(ready.path("instance").asText());
            } catch (Exception | AssertionError failure) {
                process.destroyForcibly();
                require(process.waitFor(20, TimeUnit.SECONDS), "Failed owned worker did not stop");
                input.close();
                throw failure;
            }
        }

        private void enable() throws Exception {
            require(!instance.equals(binding.instanceId()), "Distinct quota instances required");
            command(Map.of("action", "ENABLE", "scope", new ReportQuotaPolicy.Scope(binding.epoch(), instance, binding.fingerprint(),
                    binding.coverageStartedAt(), binding.minimumObservedAt()), "sourceActor", source.id));
        }

        private void arm(String mode, Set<Long> actors, int count) throws Exception {
            command(Map.of("action", "ARM", "mode", mode, "actors", actors, "count", count));
        }

        private void command(Map<String, Object> values) throws Exception {
            Map<String, Object> command = new LinkedHashMap<>(values);
            command.put("id", ++serial);
            input.println(json.writeValueAsString(command));
            require(!input.checkError(), "Owned IPC input failed");
            Path ack = directory.resolve("ack-" + serial + ".json");
            await(ack, process, 12);
            require(json.readTree(Files.readString(ack)).path("ok").asBoolean(), "Worker command failed");
        }

        @Override
        public void close() throws Exception {
            if (closed) {
                return;
            }
            closed = true;
            input.close();
            if (!process.waitFor(45, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                require(process.waitFor(20, TimeUnit.SECONDS), "Owned worker refused shutdown");
                throw new AssertionError("Owned worker required forced cleanup");
            }
            require(process.exitValue() == 0, "Owned worker failed");
        }
    }

    private static void await(Path path, Process process, int seconds) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        try (var watcher = path.getFileSystem().newWatchService()) {
            path.getParent().register(watcher, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
            while (!Files.exists(path)) {
                require(process.isAlive() && System.nanoTime() < until, "Owned IPC/readiness deadline");
                var key = watcher.poll(Math.min(TimeUnit.SECONDS.toNanos(1), until - System.nanoTime()), TimeUnit.NANOSECONDS);
                if (key != null) {
                    key.pollEvents();
                    key.reset();
                }
            }
        }
    }

    private static void write(Path path, ObjectMapper json, Object body) throws Exception {
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.writeString(tmp, json.writeValueAsString(body), StandardCharsets.UTF_8);
        Files.move(tmp, path);
    }

    private static void worker(ConfigurableApplicationContext context, ReportHttpRuntime.Target target) throws Exception {
        Path directory = Path.of(System.getenv("REPORT_TWO_NODE_WORKER")).toRealPath();
        require(directory.getParent().equals(target.output()) && directory.getFileName().toString().startsWith("report-http2-worker-"),
                "Owned worker directory required");
        ObjectMapper json = context.getBean(ObjectMapper.class);
        UUID instance = UUID.randomUUID();
        write(directory.resolve("ready.json"), json, Map.of("pid", ProcessHandle.current().pid(),
                "port", ((ServletWebServerApplicationContext) context).getWebServer().getPort(), "instance", instance));
        var control = context.getBean(ReportTwoNodeControl.class);
        try (BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = input.readLine()) != null) {
                JsonNode c = json.readTree(line);
                String action = c.path("action").asText();
                switch (action) {
                    case "ENABLE" -> {
                        ReportQuotaPolicy.Scope binding = json.treeToValue(c.path("scope"), ReportQuotaPolicy.Scope.class);
                        require(instance.equals(binding.instanceId()), "Worker instance mismatch");
                        context.getBean(SyntheticReportQuotaConfiguration.SyntheticQuotaPolicy.class).binding = binding;
                        context.getBean(SyntheticReportPolicyConfiguration.SyntheticPolicy.class).reset(c.path("sourceActor").asLong());
                    }
                    case "ARM" -> {
                        Set<Long> actors = new HashSet<>();
                        c.path("actors").forEach(actor -> actors.add(actor.asLong()));
                        control.arm(c.path("mode").asText(), actors, c.path("count").asInt());
                    }
                    case "ENTERED" -> require(control.current().entered.await(5, TimeUnit.SECONDS), "Worker request gate not entered");
                    case "FINISHED" -> require(control.current().finished.await(5, TimeUnit.SECONDS), "Worker request not completed");
                    case "RELEASE" -> control.current().release.countDown();
                    case "ROLLBACK" -> control.failAfterCharge(c.path("actor").asLong());
                    default -> throw new IllegalArgumentException("Unknown owned test command");
                }
                write(directory.resolve("ack-" + c.path("id").asInt() + ".json"), json, Map.of("ok", true));
            }
        } finally {
            context.getBean(SyntheticReportQuotaConfiguration.SyntheticQuotaPolicy.class).binding = null;
        }
        verifyNoInteractions(context.getBean(MailService.class));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Coordination {
        @Bean
        ReportTwoNodeControl reportTwoNodeControl() {
            return new ReportTwoNodeControl();
        }

        @Bean
        FilterRegistrationBean<Filter> reportTwoNodeProbe(ReportTwoNodeControl control) {
            var registration = new FilterRegistrationBean<Filter>(control.filter());
            registration.setName("reportTwoNodeProbe");
            registration.setOrder(2);
            registration.setAsyncSupported(false);
            return registration;
        }

        @Bean
        @Primary
        ReportQuotaLedger twoNodeFaultLedger(EntityManager em, ReportTwoNodeControl control) {
            return new FaultLedger(em, control);
        }
    }

    static class FaultLedger extends ReportQuotaLedger {
        private final ReportTwoNodeControl control;

        FaultLedger(EntityManager em, ReportTwoNodeControl control) {
            super(em);
            this.control = control;
        }

        @Override
        @Transactional(propagation = Propagation.MANDATORY)
        public void append(long report, long actor, long clan, Instant time) {
            super.append(report, actor, clan, time);
            if (control.rollback(actor)) {
                throw new IllegalStateException("Synthetic two-node after-charge failure");
            }
        }
    }
}
