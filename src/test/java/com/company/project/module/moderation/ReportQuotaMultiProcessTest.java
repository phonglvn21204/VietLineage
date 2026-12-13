package com.company.project.module.moderation;

import com.company.project.common.config.FreshPostgresMigrationStrategy;
import com.company.project.common.config.FreshPostgresUpgradeStrategy;
import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaPolicy;
import com.company.project.module.moderation.support.ReportQuotaTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Two actual quota JVMs (this test process and one owned worker), not two HTTP backends. */
@Tag("postgres-concurrency")
class ReportQuotaMultiProcessTest {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private DataSource source;
    private JdbcTemplate jdbc;
    private Path root;
    private String url;
    private ReportQuotaPolicy.Scope scope;

    @BeforeEach
    void ownedNativeDatabase() throws Exception {
        String parent = System.getenv("DB_URL");
        assertThat(parent).matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_(focused|full|fresh_full)");
        assertThat(System.getenv("DB_USER")).isEqualTo("vl_donation01f");
        root = Path.of(System.getenv("DONATION01F_OUTPUT")).toRealPath();
        assertThat(root.startsWith(Path.of(System.getenv("TEMP")).toRealPath())).isTrue();
        assertThat(root.getFileName().toString()).startsWith("vietlineage-donation01f-");
        var server = new DriverManagerDataSource(parent, "vl_donation01f", "");
        try (var connection = server.getConnection(); var statement = connection.createStatement();
                var row = statement.executeQuery("show data_directory")) {
            assertThat(connection.getMetaData().getDatabaseMajorVersion()).isEqualTo(16);
            assertThat(row.next()).isTrue();
            assertThat(Path.of(row.getString(1)).toRealPath()).isEqualTo(root.resolve("pgdata").toRealPath());
        }
        String name = "reportquota2jvm_" + UUID.randomUUID().toString().replace("-", "");
        new JdbcTemplate(server).execute("create database " + name);
        url = parent.substring(0, parent.lastIndexOf('/') + 1) + name;
        source = new DriverManagerDataSource(url, "vl_donation01f", "");
        boolean fresh = "true".equals(System.getenv("DB_BASELINE_VERIFY"));
        Flyway.configure().dataSource(source).locations(fresh
                        ? new String[]{FreshPostgresMigrationStrategy.LOCATION, FreshPostgresUpgradeStrategy.UPGRADE_LOCATION}
                        : new String[]{"classpath:db/migration"})
                .target(fresh ? "6" : "9").cleanDisabled(true).baselineOnMigrate(false).outOfOrder(false).load().migrate();
        jdbc = new JdbcTemplate(source);
        UUID epoch = jdbc.queryForObject("select scope_epoch from report_quota_states where id=1", UUID.class);
        Instant start = jdbc.queryForObject("select initialized_at from report_quota_states where id=1", Timestamp.class).toInstant();
        jdbc.update("update report_quota_states set mode='TEST_ONLY',profile_id=?,profile_fingerprint=?,coverage_started_at=? where id=1",
                ReportQuotaAdmission.PROFILE, "a".repeat(64), Timestamp.from(start));
        scope = new ReportQuotaPolicy.Scope(epoch, UUID.randomUUID(), "a".repeat(64), start, start);
    }

    @Test
    void lastGlobalSlotIsSharedAcrossTwoActualJvms() throws Exception {
        var admission = store(jdbc);
        List<ReportQuotaAdmission.Ticket> held = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            held.add(admission.begin(false, "127.0.0.1"));
        }
        try (Worker worker = new Worker()) {
            var gated = new ReportQuotaProcessWorker.GatedJdbc(source);
            var local = store(gated);
            race(worker, gated, Map.of("action", "BEGIN", "gated", true),
                    () -> status(() -> local.begin(false, "127.0.0.1")), 200, 429);
            assertThat(number("select count(*) from report_quota_permits")).isEqualTo(16);
            assertThat(number("select count(distinct instance_id) from report_quota_permits")).isBetween(1L, 2L);
            assertThat(held).hasSize(15);
        }
    }

    @Test
    void lastUserSlotIsSharedAndDeniedBindDoesNotFreeAnActiveGlobalPermit() throws Exception {
        var admission = store(jdbc);
        List<ReportQuotaAdmission.Ticket> held = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            var ticket = admission.begin(false, "127.0.0.1");
            ReportQuotaProcessWorker.bind(admission, ticket, 7);
            held.add(ticket);
        }
        var localTicket = admission.begin(false, "127.0.0.1");
        try (Worker worker = new Worker()) {
            String remote = worker.command(Map.of("action", "BEGIN"), 200).path("ticket").asText();
            var gated = new ReportQuotaProcessWorker.GatedJdbc(source);
            race(worker, gated, Map.of("action", "BIND", "ticket", remote, "actor", 7, "gated", true),
                    () -> status(() -> ReportQuotaProcessWorker.bind(store(gated), localTicket, 7)), 200, 429);
            assertThat(number("select count(*) from report_quota_permits where actor_id=7")).isEqualTo(4);
            assertThat(number("select count(*) from report_quota_permits")).isEqualTo(5);
            admission.complete(localTicket);
            worker.command(Map.of("action", "COMPLETE", "ticket", remote), 200);
            for (var ticket : held) {
                admission.complete(ticket);
            }
            assertThat(number("select count(*) from report_quota_permits")).isZero();
        }
    }

    @Test
    void competingFifthHourlyCaseCommitsExactlyOnceAcrossJvms() throws Exception {
        var fixture = new ReportPostgresFoundationTest();
        fixture.fixture(jdbc);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        for (int i = 0; i < 4; i++) {
            long id = tx.execute(status -> fixture.create(jdbc, ReportTargetType.FAMILY_MEMBER,
                    UUID.randomUUID(), 2, true, false, Map.of()));
            tx.executeWithoutResult(status -> fixture.start(jdbc, id));
            tx.executeWithoutResult(status -> fixture.reject(jdbc, id));
        }
        var admission = store(jdbc);
        var localTicket = admission.begin(true, "127.0.0.1");
        try (Worker worker = new Worker()) {
            String remote = worker.command(Map.of("action", "BEGIN", "write", true), 200).path("ticket").asText();
            var gated = new ReportQuotaProcessWorker.GatedJdbc(source);
            race(worker, gated, Map.of("action", "CASE", "ticket", remote, "gated", true), () -> {
                try {
                    ReportQuotaProcessWorker.createCase(source, gated, store(gated), localTicket, () -> { });
                    return 201;
                } catch (ReportException rejected) {
                    return rejected.getHttpStatus().value();
                } finally {
                    admission.complete(localTicket);
                }
            }, 201, 429);
            worker.command(Map.of("action", "COMPLETE", "ticket", remote, "write", true), 200);
            assertThat(number("select count(*) from reports")).isEqualTo(5);
            assertThat(number("select count(*) from reports where status='REJECTED'")).isEqualTo(4);
            assertThat(number("select count(*) from reports where status='PENDING'")).isEqualTo(1);
            assertThat(number("select count(*) from report_quota_charges")).isEqualTo(5);
            assertThat(number("select count(*) from report_histories where context_sealed")).isEqualTo(13);
            assertThat(number("select count(*) from report_quota_permits")).isZero();
        }
    }

    @Test
    void actualWorkerRestartKeepsAttemptCreditAndCannotCompleteOldInstanceWork() throws Exception {
        String old;
        long oldPid;
        UUID oldInstance;
        try (Worker worker = new Worker()) {
            old = worker.command(Map.of("action", "BEGIN"), 200).path("ticket").asText();
            oldPid = worker.process.pid();
            oldInstance = worker.binding.instanceId();
        }
        Bucket before = bucket("GLOBAL");
        try (Worker restarted = new Worker()) {
            assertThat(restarted.process.pid()).isNotEqualTo(oldPid);
            assertThat(restarted.binding.instanceId()).isNotEqualTo(oldInstance);
            restarted.command(Map.of("action", "COMPLETE", "ticket", old), 503);
            assertThat(bucket("GLOBAL")).isEqualTo(before);
            String next = restarted.command(Map.of("action", "BEGIN"), 200).path("ticket").asText();
            assertConsumed(before, bucket("GLOBAL"), 600, 60);
            assertThat(number("select count(*) from report_quota_permits")).isEqualTo(2);
            restarted.command(Map.of("action", "COMPLETE", "ticket", next), 200);
            assertThat(number("select count(*) from report_quota_permits")).isEqualTo(1);
            assertThatThrownBy(() -> store(jdbc).complete(new ReportQuotaAdmission.Ticket(UUID.fromString(old), scope, false)))
                    .isInstanceOfSatisfying(ReportException.class, e -> assertThat(e.getHttpStatus().value()).isEqualTo(503));
            assertThat(number("select count(*) from report_quota_permits where instance_id=?", oldInstance)).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void killedWorkerPreservesAttemptAndPermitButOnlyCommittedCaseSurvives(boolean committed) throws Exception {
        new ReportPostgresFoundationTest().fixture(jdbc);
        String old;
        long killedPid;
        Bucket attempt;
        try (Worker worker = new Worker()) {
            old = worker.command(Map.of("action", "BEGIN", "write", true), 200).path("ticket").asText();
            worker.send(Map.of("action", "CASE", "ticket", old, "holdBeforeCommit", !committed));
            JsonNode result = worker.receive(committed ? "RESULT" : "STAGED");
            if (committed) {
                assertThat(result.path("status").asInt()).isEqualTo(201);
            } else {
                assertThat(result.path("pid").asInt()).isPositive();
            }
            assertCaseRows(committed ? 1 : 0);
            attempt = bucket("USER_WRITE");
            killedPid = worker.process.pid();
            worker.crash();
        }
        assertCaseRows(committed ? 1 : 0);
        assertThat(number("select count(*) from report_quota_permits where actor_id=2")).isEqualTo(1);
        assertThat(bucket("USER_WRITE")).isEqualTo(attempt);
        try (Worker replacement = new Worker()) {
            assertThat(replacement.process.pid()).isNotEqualTo(killedPid);
            replacement.command(Map.of("action", "COMPLETE", "ticket", old, "write", true), 503);
            String next = replacement.command(Map.of("action", "BEGIN", "write", true), 200).path("ticket").asText();
            replacement.command(Map.of("action", "BIND", "ticket", next, "actor", 2), 200);
            assertConsumed(attempt, bucket("USER_WRITE"), 20, 5);
            replacement.command(Map.of("action", "COMPLETE", "ticket", next, "write", true), 200);
            assertCaseRows(committed ? 1 : 0);
            assertThat(number("select count(*) from report_quota_permits")).isEqualTo(1);
        }
    }

    private void race(Worker worker, ReportQuotaProcessWorker.GatedJdbc gated, Map<String, Object> command,
            IntSupplier local, int accepted, int denied) throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger pid = new AtomicInteger();
        gated.gate = value -> {
            pid.set(value);
            ready.countDown();
            try {
                assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Test coordination interrupted", failure);
            }
        };
        var executor = Executors.newSingleThreadExecutor();
        try {
            worker.send(command);
            int otherPid = worker.receive("LOCK").path("pid").asInt();
            var future = executor.submit(local::getAsInt);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(pid.get()).isPositive().isNotEqualTo(otherPid);
            worker.input.println("GO");
            go.countDown();
            int remote = worker.receive("RESULT").path("status").asInt();
            assertThat(List.of(future.get(15, TimeUnit.SECONDS), remote)).containsExactlyInAnyOrder(accepted, denied);
        } finally {
            go.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private ReportQuotaAdmission store(JdbcTemplate template) {
        return ReportQuotaProcessWorker.store(source, template, scope);
    }

    private int status(Runnable work) {
        try {
            work.run();
            return 200;
        } catch (ReportException rejected) {
            return rejected.getHttpStatus().value();
        }
    }

    private void assertCaseRows(long count) {
        assertThat(number("select count(*) from reports")).isEqualTo(count);
        assertThat(number("select count(*) from report_quota_charges")).isEqualTo(count);
        assertThat(number("select count(*) from report_histories where context_sealed")).isEqualTo(count);
        assertThat(number("select count(*) from audit_logs where action like 'REPORT_%'")).isEqualTo(count);
    }

    private Bucket bucket(String kind) {
        return jdbc.queryForObject("select credit_units,refilled_at from report_quota_buckets where kind=?",
                (row, n) -> new Bucket(row.getLong(1), row.getTimestamp(2).toInstant()), kind);
    }

    private void assertConsumed(Bucket before, Bucket after, int rate, int burst) {
        assertThat(after.credit()).isEqualTo(ReportQuotaTokens.refill(before.credit(), rate, burst,
                before.time(), after.time()) - ReportQuotaTokens.TOKEN_UNITS);
    }

    private long number(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private record Bucket(long credit, Instant time) {
    }

    private final class Worker implements AutoCloseable {
        private final ReportQuotaPolicy.Scope binding = new ReportQuotaPolicy.Scope(scope.epoch(), UUID.randomUUID(),
                scope.fingerprint(), scope.coverageStartedAt(), scope.minimumObservedAt());
        private final BlockingQueue<String> output = new LinkedBlockingQueue<>();
        private final Process process;
        private final PrintWriter input;
        private final Thread reader;
        private boolean killed;

        private Worker() throws Exception {
            Path directory = Files.createDirectory(root.resolve("report-quota-worker-" + UUID.randomUUID()));
            Path testClasses = Path.of(ReportQuotaProcessWorker.class.getProtectionDomain().getCodeSource()
                    .getLocation().toURI()).toRealPath();
            assertThat(testClasses.startsWith(root)).isTrue();
            String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
            ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java.exe").toString(),
                    "-Duser.timezone=UTC", "-Dreport.quota.worker.test-classes=" + testClasses,
                    "-cp", classpath, ReportQuotaProcessWorker.class.getName());
            builder.environment().put("REPORT_QUOTA_WORKER_URL", url);
            builder.redirectError(directory.resolve("worker-error.log").toFile());
            process = builder.start();
            input = new PrintWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8), true);
            reader = new Thread(() -> {
                try (BufferedReader lines = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = lines.readLine()) != null) {
                        if (line.startsWith(ReportQuotaProcessWorker.PREFIX)) {
                            output.add(line.substring(ReportQuotaProcessWorker.PREFIX.length()));
                        }
                    }
                } catch (Exception failure) {
                    output.add("{\"event\":\"READER_FAILED\"}");
                } finally {
                    output.add("{\"event\":\"EOF\"}");
                }
            }, "owned-report-quota-output");
            reader.start();
            try {
                input.println(json.writeValueAsString(binding));
                JsonNode ready = receive("READY");
                assertThat(ready.path("pid").asLong()).isEqualTo(process.pid()).isNotEqualTo(ProcessHandle.current().pid());
                assertThat(ready.path("instance").asText()).isEqualTo(binding.instanceId().toString());
            } catch (Exception | AssertionError failure) {
                crash();
                throw failure;
            }
        }

        private void send(Map<String, Object> command) throws Exception {
            input.println(json.writeValueAsString(command));
            assertThat(input.checkError()).isFalse();
        }

        private JsonNode receive(String event) throws Exception {
            String line = output.poll(20, TimeUnit.SECONDS);
            assertThat(line).as("bounded owned-worker response").isNotNull();
            JsonNode result = json.readTree(line);
            assertThat(result.path("event").asText()).isEqualTo(event);
            return result;
        }

        private JsonNode command(Map<String, Object> command, int expected) throws Exception {
            send(command);
            JsonNode result = receive("RESULT");
            assertThat(result.path("status").asInt()).isEqualTo(expected);
            return result;
        }

        private void crash() throws Exception {
            killed = true;
            process.destroyForcibly();
            assertThat(process.waitFor(15, TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).isNotZero();
            input.close();
            reader.join(5000);
            assertThat(reader.isAlive()).isFalse();
        }

        @Override
        public void close() throws Exception {
            if (killed) {
                return;
            }
            input.close();
            if (!process.waitFor(15, TimeUnit.SECONDS)) {
                crash();
                throw new AssertionError("Owned worker did not stop on EOF");
            }
            reader.join(5000);
            assertThat(reader.isAlive()).isFalse();
            assertThat(process.exitValue()).isZero();
        }
    }
}
