package com.company.project.module.moderation;

import com.company.project.VietLineageApplication;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.donation.DonationBackupVerification;
import com.company.project.module.donation.support.DonationBankPolicy;
import com.company.project.module.donation.support.DonationProofStore;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaPolicy;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.website.support.UnapprovedWebsiteSharingPolicy;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.company.project.module.moderation.ReportHttpRuntime.require;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** Isolated negative-only drill; never a recovery coordinator or production release authority. */
public final class ReportRecoveryHttpVerification {
    private final ReportHttpRuntime.Target target;
    private final ObjectMapper json = new ObjectMapper();
    private int requests;

    private ReportRecoveryHttpVerification(ReportHttpRuntime.Target target) {
        this.target = target;
    }

    public static void main(String[] args) {
        try {
            require("true".equals(System.getenv("REPORT_RECOVERY_E2E")), "Recovery test opt-in required");
            var target = ReportHttpRuntime.beforeSpring(System.getenv("DB_URL"));
            var test = new ReportRecoveryHttpVerification(target);
            if (args.length == 1 && "restored".equals(args[0])) {
                test.restored();
            } else {
                require(args.length == 0 && target.url().endsWith("_report_http"), "Original owned database required");
                test.run();
            }
        } catch (Throwable error) {
            System.err.println("REPORT RECOVERY FAIL " + error.getClass().getSimpleName());
            for (StackTraceElement at : error.getStackTrace()) {
                if (at.getClassName().equals(ReportRecoveryHttpVerification.class.getName())) {
                    System.err.println("REPORT RECOVERY location=" + at.getLineNumber() + " method=" + at.getMethodName());
                    break;
                }
            }
            System.exit(1);
        }
    }

    private ConfigurableApplicationContext start(boolean quarantined) throws Exception {
        List<Class<?>> sources = new ArrayList<>(List.of(VietLineageApplication.class, ReportHttpE2EVerification.Providers.class,
                SyntheticReportPolicyConfiguration.class, SyntheticReportQuotaConfiguration.class,
                ReportTransportHttpVerification.TransportConfiguration.class));
        if (quarantined) {
            sources.add(QuarantineConfiguration.class);
        }
        String profiles = "true".equals(System.getenv("DB_BASELINE_VERIFY")) ? "postgres,postgres-fresh-upgrade" : "postgres";
        ConfigurableApplicationContext context = new SpringApplicationBuilder(sources.toArray(Class<?>[]::new)).run(
                "--spring.profiles.active=" + profiles, "--spring.datasource.url=" + target.url(),
                "--spring.datasource.username=" + target.user(), "--spring.datasource.password=",
                "--spring.jpa.hibernate.ddl-auto=validate", "--spring.flyway.enabled=true", "--spring.flyway.baseline-on-migrate=false",
                "--server.address=127.0.0.1", "--server.port=0", "--server.forward-headers-strategy=NONE",
                "--server.compression.enabled=false", "--spring.datasource.hikari.minimum-idle=0",
                "--app.event-reminders.enabled=false", "--management.health.mail.enabled=false",
                "--logging.level.root=WARN", "--logging.level.com.company.project=WARN",
                "--logging.level.org.springframework.boot.autoconfigure.security=ERROR");
        try {
            ReportHttpRuntime.attest(target, context.getBean(DataSource.class));
            require(context.getBean(WebsiteSharingPolicy.class) instanceof UnapprovedWebsiteSharingPolicy, "Sharing must stay closed");
            var server = (TomcatWebServer) ((ServletWebServerApplicationContext) context).getWebServer();
            var protocol = (ReportTestProtocol) server.getTomcat().getConnector().getProtocolHandler();
            require(protocol.getAddress().isLoopbackAddress(), "Effective connector must be loopback");
            origin(context);
            return context;
        } catch (Throwable error) {
            context.close();
            throw error;
        }
    }

    private void run() throws Exception {
        Account reporter;
        long clan;
        long report;
        String restoredUrl;
        Map<String, Object> replay;
        Object snapshot;
        try (ConfigurableApplicationContext context = start(false)) {
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            require(number(jdbc, "select count(*) from reports") == 0, "New empty Report fixture required");
            Map<String, String> mailbox = new HashMap<>();
            doAnswer(call -> { mailbox.put(call.getArgument(0), call.getArgument(1)); return null; })
                    .when(context.getBean(MailService.class)).sendEmailVerificationOtp(anyString(), anyString());
            String url = origin(context);
            Account owner = account(url, mailbox);
            reporter = account(url, mailbox);
            Account source = account(url, mailbox);
            require(Set.of(owner.id(), reporter.id(), source.id()).size() == 3, "Distinct fake users required");
            clan = data(call(url, owner, "POST", "/api/v1/clans", Map.of("name", "Synthetic recovery clan", "code", "RQ-" + UUID.randomUUID()), 201)).path("id").asLong();
            call(url, owner, "POST", "/api/v1/clans/" + clan + "/members", Map.of("userId", reporter.id()), 201);
            long tree = data(call(url, owner, "POST", "/api/v1/family-trees", Map.of("clanId", clan, "name", "Synthetic recovery tree"), 201)).path("id").asLong();
            var state = jdbc.queryForMap("select scope_epoch,initialized_at from report_quota_states where id=1");
            Instant beginning = ((Timestamp) state.get("initialized_at")).toInstant();
            jdbc.update("update report_quota_states set mode='TEST_ONLY',profile_id=?,profile_fingerprint=?,coverage_started_at=? where id=1",
                    ReportQuotaAdmission.PROFILE, "d".repeat(64), Timestamp.from(beginning));
            context.getBean(SyntheticReportQuotaConfiguration.SyntheticQuotaPolicy.class).binding = new ReportQuotaPolicy.Scope(
                    UUID.fromString(state.get("scope_epoch").toString()), UUID.randomUUID(), "d".repeat(64), beginning, beginning);
            context.getBean(SyntheticReportPolicyConfiguration.SyntheticPolicy.class).reset(source.id());
            Map<String, Object> first = body(url, owner, tree);
            report = data(call(url, reporter, "POST", "/api/v1/clans/" + clan + "/reports", first, 201)).path("id").asLong();
            JsonNode own = data(call(url, reporter, "GET", "/api/v1/reports/me/" + report, null, 200));
            require(own.path("id").asLong() == report, "Positive own-read control failed");
            settled(jdbc);
            snapshot = DonationBackupVerification.databaseFingerprint(context.getBean(DataSource.class));
            restoredUrl = new ReportHttpDatabaseVerification(context.getBean(DataSource.class), target.output()).restore(target.url());
            replay = body(url, owner, tree);
            call(url, reporter, "POST", "/api/v1/clans/" + clan + "/reports", replay, 201);
            settled(jdbc);
            require(number(jdbc, "select count(*) from reports") == 2 && number(jdbc, "select count(*) from report_quota_charges") == 2,
                    "Post-backup committed case/charge missing");
            mocks(context);
        }
        // The original app is closed before any restored listener starts. This is not distributed fencing proof.
        var restored = new DriverManagerDataSource(restoredUrl, target.user(), "");
        JdbcTemplate jdbc = new JdbcTemplate(restored);
        require(snapshot.equals(DonationBackupVerification.databaseFingerprint(restored)), "Restore is not the captured snapshot");
        require(number(jdbc, "select count(*) from reports") == 1 && number(jdbc, "select count(*) from report_quota_charges") == 1,
                "Stale restore must really omit both newer case and charge");
        require(jdbc.queryForObject("select count(*) from reports where request_id=?", Long.class, replay.get("requestId")) == 0,
                "Post-backup request must actually be absent from restore");
        int childRequests = 0;
        Set<Long> childPids = new HashSet<>();
        for (String hint : List.of("MISSING", "STALE", "APPARENTLY_COMPLETE")) {
            child(restoredUrl, hint, reporter, clan, report, replay);
            JsonNode summary = json.readTree(target.output().resolve("report-recovery-" + hint + "-summary.json").toFile());
            require(summary.path("failures").asInt(-1) == 0 && summary.path("workerInvocations").asInt(-1) == 0
                    && summary.path("pid").asLong() > 0 && summary.path("curlRequests").asInt() == 13, "Child evidence incomplete");
            childRequests += summary.path("curlRequests").asInt();
            require(childPids.add(summary.path("pid").asLong()), "Restart must use a distinct JVM");
            require(snapshot.equals(DonationBackupVerification.databaseFingerprint(restored)), "Quarantine changed restored rows/sequences/schema");
        }
        Map<String, Object> result = Map.of("setupCurlRequests", requests, "quarantineCurlRequests", childRequests,
                "restartProcesses", 3, "failures", 0, "staleReports", 1, "staleCharges", 1,
                "workerInvocations", 0, "realReportEnabled", false, "releaseImplemented", false,
                "legacy", !"true".equals(System.getenv("DB_BASELINE_VERIFY")));
        Files.writeString(target.output().resolve("report-recovery-summary.json"), json.writeValueAsString(result), StandardCharsets.UTF_8);
        System.out.println("REPORT RECOVERY SUMMARY " + json.writeValueAsString(result));
    }

    private void restored() throws Exception {
        require(target.url().endsWith("_report_restore"), "Only restored owned database may expose quarantine listener");
        JsonNode input = json.readTree(new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine());
        Account reporter = new Account(input.path("id").asLong(), input.path("token").asText());
        long clan = input.path("clan").asLong();
        long report = input.path("report").asLong();
        try (ConfigurableApplicationContext context = start(true)) {
            var gate = context.getBean(ReportRecoveryQuarantine.class);
            var policy = context.getBean(SyntheticReportQuotaConfiguration.SyntheticQuotaPolicy.class);
            require(policy.scope().isEmpty(), "Missing quota scope control required");
            require(gate.gaps().contains(ReportRecoveryQuarantine.Gap.RELEASE_NOT_IMPLEMENTED), "No positive authority allowed");
            String hint = System.getenv("REPORT_RECOVERY_HINT");
            Set<ReportRecoveryQuarantine.Gap> expectedGaps = switch (hint) {
                case "MISSING" -> Set.of(ReportRecoveryQuarantine.Gap.RELEASE_NOT_IMPLEMENTED, ReportRecoveryQuarantine.Gap.MISSING_HINT);
                case "STALE" -> Set.of(ReportRecoveryQuarantine.Gap.RELEASE_NOT_IMPLEMENTED, ReportRecoveryQuarantine.Gap.STALE_HINT);
                case "APPARENTLY_COMPLETE" -> Set.of(ReportRecoveryQuarantine.Gap.RELEASE_NOT_IMPLEMENTED);
                default -> throw new AssertionError("Unknown synthetic hint");
            };
            require(gate.gaps().equals(expectedGaps), "Synthetic hint classification mismatch");
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            Object before = DonationBackupVerification.databaseFingerprint(context.getBean(DataSource.class));
            String url = origin(context);
            String queue = "/api/v1/clans/" + clan + "/reports";
            call(url, reporter, "GET", "/api/v1/reports/me", null, 503);
            call(url, reporter, "GET", "/api/v1/reports/me/" + report, null, 503);
            call(url, reporter, "GET", queue, null, 503);
            call(url, reporter, "GET", queue + "/" + report, null, 503);
            call(url, reporter, "POST", queue, input.path("replay"), 503);
            call(url, reporter, "GET", queue + "/" + report + "/history", null, 503);
            call(url, reporter, "POST", queue + "/" + report + "/start-review", Map.of("expectedVersion", 0, "expectedTargetVersion", 0), 503);
            call(url, reporter, "POST", queue + "/" + report + "/conclusion", Map.of("expectedVersion", 0), 503);
            call(url, reporter, "GET", "/api/v1/users/me", null, 503);
            call(url, null, "GET", "/api/v1/reports/me", null, 503);
            call(url, new Account(0, "invalid"), "GET", "/api/v1/reports/me", null, 503);
            call(url, null, "POST", "/api/v1/auth/login", Map.of(), 503);
            call(url, null, "GET", "/api/v1/health", null, 503);
            AtomicInteger invoked = new AtomicInteger();
            Runnable provider = mock(Runnable.class);
            var executor = Executors.newSingleThreadExecutor();
            try {
                require(executor.submit(() -> {
                    try {
                        gate.runWorker(() -> { invoked.incrementAndGet(); provider.run(); jdbc.execute("select 1"); });
                        return false;
                    } catch (ReportRecoveryQuarantine.Quarantined expected) {
                        return true;
                    }
                }).get(5, TimeUnit.SECONDS), "Synthetic worker was not blocked");
            } finally {
                executor.shutdownNow();
                require(executor.awaitTermination(5, TimeUnit.SECONDS), "Owned worker did not stop");
            }
            verifyNoInteractions(provider, context.getBean(MailService.class));
            mocks(context);
            require(invoked.get() == 0 && before.equals(DonationBackupVerification.databaseFingerprint(context.getBean(DataSource.class))),
                    "Blocked work modified restored database");
            Map<String, Object> result = Map.of("hint", hint, "pid", ProcessHandle.current().pid(), "curlRequests", requests,
                    "workerInvocations", invoked.get(), "failures", 0);
            Files.writeString(target.output().resolve("report-recovery-" + hint + "-summary.json"), json.writeValueAsString(result), StandardCharsets.UTF_8);
            System.out.println("REPORT RECOVERY CHILD PASS " + hint + "; HTTP=" + requests + "; worker=0; full fingerprint unchanged");
        }
    }

    private void child(String url, String hint, Account reporter, long clan, long report, Map<String, Object> replay) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java.exe").toString(),
                "-Duser.timezone=UTC", "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true", "-cp", System.getProperty("java.class.path"),
                ReportRecoveryHttpVerification.class.getName(), "restored");
        builder.environment().put("DB_URL", url);
        builder.environment().put("SPRING_DATASOURCE_URL", url);
        builder.environment().put("REPORT_RECOVERY_HINT", hint);
        builder.redirectErrorStream(true).redirectOutput(target.output().resolve("report-recovery-" + hint + "-private.log").toFile());
        Process process = builder.start();
        try {
            try (var stdin = process.getOutputStream()) {
                stdin.write((json.writeValueAsString(Map.of("id", reporter.id(), "token", reporter.token(), "clan", clan,
                        "report", report, "replay", replay)) + "\n").getBytes(StandardCharsets.UTF_8));
            }
            require(process.waitFor(120, TimeUnit.SECONDS) && process.exitValue() == 0, "Owned quarantine child failed; private sanitized diagnostics retained");
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                require(process.waitFor(10, TimeUnit.SECONDS), "Owned quarantine child did not stop");
            }
        }
    }

    private Account account(String url, Map<String, String> mailbox) throws Exception {
        String email = "recovery-" + UUID.randomUUID() + "@example.test";
        String password = "Synthetic-" + UUID.randomUUID() + "-Aa1!";
        long id = data(call(url, null, "POST", "/api/v1/auth/register", Map.of("email", email, "password", password,
                "fullName", "Synthetic recovery actor"), 201)).path("id").asLong();
        call(url, null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 403);
        String otp = mailbox.remove(email);
        require(otp != null, "Mock email verification missing");
        call(url, null, "POST", "/api/v1/auth/verify-email", Map.of("email", email, "otp", otp), 200);
        JsonNode login = data(call(url, null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 200));
        require(login.at("/user/id").asLong() == id && !login.path("accessToken").asText().isBlank(), "HTTP login identity mismatch");
        return new Account(id, login.path("accessToken").asText());
    }

    private Map<String, Object> body(String url, Account owner, long tree) throws Exception {
        long member = data(call(url, owner, "POST", "/api/v1/family-members", Map.of("familyTreeId", tree,
                "fullName", "Synthetic recovery member"), 201)).path("id").asLong();
        return Map.of("requestId", UUID.randomUUID(), "target", Map.of("type", "FAMILY_MEMBER", "treeId", tree, "memberId", member),
                "reasonCode", "PROFILE_INACCURACY", "description", "Synthetic recovery content", "concernsOwner", false);
    }

    private JsonNode call(String url, Account actor, String method, String path, Object body, int expected) throws Exception {
        Path directory = Files.createTempDirectory(target.output(), "report-recovery-curl-");
        Path request = directory.resolve("request.json");
        Path response = directory.resolve("response.json");
        Path headers = directory.resolve("headers.txt");
        Process curl = null;
        try {
            List<String> args = new ArrayList<>(List.of("curl.exe", "-sS", "--noproxy", "*", "--connect-timeout", "5", "--max-time", "15",
                    "--max-filesize", "1048576", "-X", method, "-o", response.toString(), "-D", headers.toString(), "-w", "%{http_code}", "--config", "-"));
            if (body != null) {
                Files.write(request, json.writeValueAsBytes(body));
                args.addAll(List.of("-H", "Content-Type: application/json", "--data-binary", "@" + request));
            }
            args.add(url + path);
            curl = new ProcessBuilder(args).start();
            try (var stdin = curl.getOutputStream()) {
                if (actor != null) {
                    require(actor.token().matches("[A-Za-z0-9_.-]+"), "Unsafe synthetic token encoding");
                    stdin.write(("header = \"Authorization: Bearer " + actor.token() + "\"\n").getBytes(StandardCharsets.US_ASCII));
                }
            }
            boolean finished = curl.waitFor(20, TimeUnit.SECONDS);
            if (!finished) {
                curl.destroyForcibly();
                require(curl.waitFor(5, TimeUnit.SECONDS), "Owned curl did not stop after deadline");
            }
            String status = new String(curl.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).trim();
            int actual = status.matches("[0-9]{3}") ? Integer.parseInt(status) : -1;
            requests++;
            JsonNode parsed = null;
            boolean validJson = false;
            try (JsonParser parser = json.createParser(Files.readAllBytes(response))) {
                parsed = json.readTree(parser);
                validJson = parsed != null && parsed.isObject() && parser.nextToken() == null;
            } catch (Exception ignored) {
                // Keep only a sanitized parse result, never log a body that may contain credentials.
            }
            Files.writeString(target.output().resolve("report-recovery-status.log"), "HTTP=" + actual + " expected=" + expected
                    + " json=" + validJson + " envelope=" + (validJson ? parsed.path("status").asInt(-1) : -1) + "\n",
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            require(finished && curl.exitValue() == 0 && validJson, "Curl/JSON failure; measured status retained");
            require(actual == expected, "Measured status mismatch; JSON was parsed before assertion");
            if (expected == 503) {
                require(parsed.size() == 2 && parsed.path("status").asInt() == 503
                        && "Restore quarantine".equals(parsed.path("message").asText()), "Quarantine leaked a projection or wrong error");
                String h = Files.readString(headers).toLowerCase(Locale.ROOT);
                require(h.contains("cache-control: no-store") && h.contains("referrer-policy: no-referrer"), "Quarantine privacy headers missing");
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

    private static void settled(JdbcTemplate jdbc) {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (number(jdbc, "select count(*) from report_quota_permits") != 0 && System.nanoTime() < until) {
            Thread.onSpinWait();
        }
        require(number(jdbc, "select count(*) from report_quota_permits") == 0, "Original requests did not complete");
    }

    private static long number(JdbcTemplate jdbc, String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private static JsonNode data(JsonNode value) {
        return value.path("data");
    }

    private static String origin(ConfigurableApplicationContext context) {
        int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        require(port > 0 && port != 8080, "Owned loopback port required");
        return "http://127.0.0.1:" + port;
    }

    private static void mocks(ConfigurableApplicationContext context) {
        verifyNoInteractions(context.getBean(TwilioVerifyClient.class), context.getBean(GoongMapsService.class), context.getBean(StorageService.class),
                context.getBean(EvidenceFileStorage.class), context.getBean(DonationBankPolicy.class), context.getBean(DonationProofStore.class));
    }

    private record Account(long id, String token) {
        @Override
        public String toString() {
            return "Synthetic recovery account [REDACTED]";
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class QuarantineConfiguration {
        @Bean
        ReportRecoveryQuarantine recoveryQuarantine() {
            String scope = System.getenv("DB_URL");
            String choice = System.getenv("REPORT_RECOVERY_HINT");
            ReportRecoveryQuarantine.Hint hint;
            if ("MISSING".equals(choice)) {
                hint = null;
            } else if ("STALE".equals(choice) || "APPARENTLY_COMPLETE".equals(choice)) {
                hint = new ReportRecoveryQuarantine.Hint(scope, "STALE".equals(choice) ? 1 : 2,
                        Set.of("DATA", "ATTEMPTS", "PRIVACY", "KEYS", "FENCE"));
            } else {
                throw new IllegalStateException("Explicit synthetic hint scenario required");
            }
            return new ReportRecoveryQuarantine(scope, 2, hint);
        }

        @Bean
        FilterRegistrationBean<Filter> recoveryIngress(ReportRecoveryQuarantine quarantine) {
            var registration = new FilterRegistrationBean<Filter>(quarantine.ingress());
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
            registration.setUrlPatterns(List.of("/*"));
            registration.setDispatcherTypes(EnumSet.allOf(DispatcherType.class));
            registration.setAsyncSupported(true);
            return registration;
        }
    }
}
