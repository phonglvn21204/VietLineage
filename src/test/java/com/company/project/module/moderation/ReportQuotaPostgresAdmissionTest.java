package com.company.project.module.moderation;

import com.company.project.common.config.FreshPostgresMigrationStrategy;
import com.company.project.common.config.FreshPostgresUpgradeStrategy;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaPolicy;
import com.company.project.module.moderation.support.ReportQuotaTokens;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

/** Real migrated PG16, separate physical transactions. Not a two-JVM/HTTP or recovery proof. */
@Tag("postgres-concurrency")
class ReportQuotaPostgresAdmissionTest {
    private DataSource source;
    private JdbcTemplate jdbc;
    private ReportQuotaPolicy.Scope scope;

    @BeforeEach
    void ownedNativeDatabase() throws Exception {
        String url = System.getenv("DB_URL");
        assertThat(url).matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_(focused|full|fresh_full)");
        assertThat(System.getenv("DB_USER")).isEqualTo("vl_donation01f");
        Path root = Path.of(System.getenv("DONATION01F_OUTPUT")).toRealPath();
        assertThat(root.startsWith(Path.of(System.getenv("TEMP")).toRealPath())).isTrue();
        assertThat(root.getFileName().toString()).startsWith("vietlineage-donation01f-");
        var server = new DriverManagerDataSource(url, "vl_donation01f", "");
        try (var connection = server.getConnection(); var statement = connection.createStatement();
                var row = statement.executeQuery("show data_directory")) {
            assertThat(connection.getMetaData().getDatabaseMajorVersion()).isEqualTo(16);
            assertThat(row.next()).isTrue();
            assertThat(Path.of(row.getString(1)).toRealPath()).isEqualTo(root.resolve("pgdata").toRealPath());
        }
        String name = "reportquota_" + UUID.randomUUID().toString().replace("-", "");
        new JdbcTemplate(server).execute("create database " + name);
        source = new DriverManagerDataSource(url.substring(0, url.lastIndexOf('/') + 1) + name, "vl_donation01f", "");
        boolean fresh = "true".equals(System.getenv("DB_BASELINE_VERIFY"));
        Flyway.configure().dataSource(source).locations(fresh
                        ? new String[]{FreshPostgresMigrationStrategy.LOCATION, FreshPostgresUpgradeStrategy.UPGRADE_LOCATION}
                        : new String[]{"classpath:db/migration"})
                .target(fresh ? "6" : "9").cleanDisabled(true).baselineOnMigrate(false).outOfOrder(false).load().migrate();
        jdbc = new JdbcTemplate(source);
        UUID epoch = jdbc.queryForObject("select scope_epoch from report_quota_states where id=1", UUID.class);
        var start = jdbc.queryForObject("select initialized_at from report_quota_states where id=1", Timestamp.class).toInstant();
        jdbc.update("update report_quota_states set mode='TEST_ONLY',profile_id=?,profile_fingerprint=?,coverage_started_at=? where id=1",
                ReportQuotaAdmission.PROFILE, "a".repeat(64), Timestamp.from(start));
        scope = new ReportQuotaPolicy.Scope(epoch, UUID.randomUUID(), "a".repeat(64), start, start);
    }

    @Test
    void lastGlobalPermitHasOneWinnerOnIndependentBackends() throws Exception {
        var first = store(scope, jdbc);
        List<ReportQuotaAdmission.Ticket> active = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            active.add(first.begin(false, "127.0.0.1"));
        }
        CyclicBarrier gate = new CyclicBarrier(2);
        AtomicInteger a = new AtomicInteger();
        AtomicInteger b = new AtomicInteger();
        var otherScope = otherInstance();
        var left = store(scope, coordinated(gate, a));
        var right = store(otherScope, coordinated(gate, b));
        var workers = Executors.newFixedThreadPool(2);
        try {
            var one = workers.submit(() -> beginStatus(left));
            var two = workers.submit(() -> beginStatus(right));
            assertThat(List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 429);
            assertThat(a.get()).isPositive().isNotEqualTo(b.get());
            assertThat(jdbc.queryForObject("select count(*) from report_quota_permits", Long.class)).isEqualTo(16);
            assertThat(jdbc.queryForObject("select count(distinct instance_id) from report_quota_permits", Long.class)).isBetween(1L, 2L);
        } finally {
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
        // These are deliberately retained active-work fixtures, not auto-expired permits.
        assertThat(active).hasSize(15);
    }

    @Test
    void lastUserSlotHasOneWinnerAndRejectedBindKeepsGlobalPermitUntilCompletion() throws Exception {
        var first = store(scope, jdbc);
        for (int i = 0; i < 3; i++) {
            var ticket = first.begin(false, "127.0.0.1");
            first.enter(ticket);
            try {
                first.bindCurrent(7);
            } finally {
                first.leave();
            }
        }
        var otherScope = otherInstance();
        var leftTicket = first.begin(false, "127.0.0.1");
        var second = store(otherScope, jdbc);
        var rightTicket = second.begin(false, "127.0.0.1");
        CyclicBarrier gate = new CyclicBarrier(2);
        AtomicInteger a = new AtomicInteger();
        AtomicInteger b = new AtomicInteger();
        var left = store(scope, coordinated(gate, a));
        var right = store(otherScope, coordinated(gate, b));
        var workers = Executors.newFixedThreadPool(2);
        try {
            var one = workers.submit(() -> bindStatus(left, leftTicket));
            var two = workers.submit(() -> bindStatus(right, rightTicket));
            assertThat(List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 429);
            assertThat(a.get()).isPositive().isNotEqualTo(b.get());
            assertThat(jdbc.queryForObject("select count(*) from report_quota_permits where actor_id=7", Long.class)).isEqualTo(4);
            assertThat(jdbc.queryForObject("select count(*) from report_quota_permits", Long.class)).isEqualTo(5);
            first.complete(leftTicket);
            second.complete(rightTicket);
            assertThat(jdbc.queryForObject("select count(*) from report_quota_permits", Long.class)).isEqualTo(3);
        } finally {
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void restartSharesAttemptCreditAndDoesNotOwnPreviousInstanceWork() {
        var first = store(scope, jdbc);
        var old = first.begin(false, "127.0.0.1");
        var before = jdbc.queryForMap("select credit_units,refilled_at from report_quota_buckets where kind='GLOBAL'");
        var nextScope = otherInstance();
        var restarted = store(nextScope, jdbc);
        var next = restarted.begin(false, "127.0.0.1");
        var after = jdbc.queryForMap("select credit_units,refilled_at from report_quota_buckets where kind='GLOBAL'");
        var beforeTime = jdbc.queryForObject("select ?::timestamptz", Timestamp.class, before.get("refilled_at")).toInstant();
        var afterTime = jdbc.queryForObject("select ?::timestamptz", Timestamp.class, after.get("refilled_at")).toInstant();
        assertThat(((Number) after.get("credit_units")).longValue()).isEqualTo(ReportQuotaTokens.refill(
                ((Number) before.get("credit_units")).longValue(), 600, 60, beforeTime, afterTime) - ReportQuotaTokens.TOKEN_UNITS);
        assertThatThrownBy(() -> restarted.complete(new ReportQuotaAdmission.Ticket(old.id(), nextScope, false)))
                .isInstanceOfSatisfying(ReportException.class, e -> assertThat(e.getHttpStatus().value()).isEqualTo(503));
        assertThat(jdbc.queryForObject("select count(*) from report_quota_permits", Long.class)).isEqualTo(2);
        first.complete(old);
        restarted.complete(next);
        assertThat(jdbc.queryForObject("select count(*) from report_quota_permits", Long.class)).isZero();
    }

    @Test
    void attemptSurvivesIndependentDomainRollbackAndModeClosureDeniesAdmission() {
        var store = store(scope, jdbc);
        var ticket = store.begin(true, "127.0.0.1");
        store.enter(ticket);
        try {
            store.bindCurrent(7);
            new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(status -> {
                store.checkCase(7, 9, jdbc.queryForObject("select last_observed_at from report_quota_states where id=1", Timestamp.class).toInstant());
                status.setRollbackOnly();
            });
            assertThat(jdbc.queryForObject("select credit_units from report_quota_buckets where kind='USER_WRITE'", Long.class)).isEqualTo(240_000_000L);
        } finally {
            store.leave();
            store.complete(ticket);
        }
        jdbc.update("update report_quota_states set mode='CLOSED' where id=1");
        assertThatThrownBy(() -> store.begin(false, "127.0.0.1")).isInstanceOfSatisfying(ReportException.class,
                e -> assertThat(e.getHttpStatus().value()).isEqualTo(503));
        assertThat(jdbc.queryForObject("select count(*) from report_quota_charges", Long.class)).isZero();
    }

    @Test
    void exactLockTimeoutFailsClosedWithoutPartialAttemptAndOtherSqlErrorsAreNotMasked() throws Exception {
        var store = store(scope, jdbc);
        try (var blocker = source.getConnection()) {
            blocker.setAutoCommit(false);
            var held = new JdbcTemplate(new SingleConnectionDataSource(blocker, true));
            held.queryForList("select id from report_quota_states where id=1 for update");
            assertThatThrownBy(() -> store.begin(false, "127.0.0.1")).isInstanceOfSatisfying(ReportException.class,
                    e -> assertThat(e.getHttpStatus().value()).isEqualTo(503));
            blocker.rollback();
        }
        assertThat(jdbc.queryForObject("select count(*) from report_quota_buckets", Long.class)).isZero();
        jdbc.execute("alter table report_quota_buckets rename to synthetic_unavailable_buckets");
        assertThatThrownBy(() -> store.begin(false, "127.0.0.1")).isInstanceOf(BadSqlGrammarException.class);
    }

    @Test
    void terminalCasesStillChargeHourlyWindowAndCompetingFifthCaseCommitsOnce() throws Exception {
        var fixture = new ReportPostgresFoundationTest();
        fixture.fixture(jdbc);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        for (int i = 0; i < 4; i++) {
            Long id = tx.execute(status -> fixture.create(jdbc, ReportTargetType.FAMILY_MEMBER,
                    UUID.randomUUID(), 2, true, false, Map.of()));
            tx.executeWithoutResult(status -> fixture.start(jdbc, id));
            tx.executeWithoutResult(status -> fixture.reject(jdbc, id));
        }
        assertThat(jdbc.queryForObject("select count(*) from reports where status='REJECTED'", Long.class)).isEqualTo(4);
        var left = store(scope, jdbc);
        var right = store(otherInstance(), jdbc);
        var oneTicket = left.begin(true, "127.0.0.1");
        var twoTicket = right.begin(true, "127.0.0.1");
        AtomicInteger a = new AtomicInteger();
        AtomicInteger b = new AtomicInteger();
        CyclicBarrier gate = new CyclicBarrier(2);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var one = workers.submit(() -> caseStatus(left, oneTicket, fixture, gate, a));
            var two = workers.submit(() -> caseStatus(right, twoTicket, fixture, gate, b));
            assertThat(List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS))).containsExactlyInAnyOrder(201, 429);
            assertThat(a.get()).isPositive().isNotEqualTo(b.get());
            assertThat(jdbc.queryForObject("select count(*) from reports", Long.class)).isEqualTo(5);
            assertThat(jdbc.queryForObject("select count(*) from report_quota_charges", Long.class)).isEqualTo(5);
            assertThat(jdbc.queryForObject("select count(*) from report_quota_permits", Long.class)).isZero();
        } finally {
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private int caseStatus(ReportQuotaAdmission store, ReportQuotaAdmission.Ticket ticket,
            ReportPostgresFoundationTest fixture, CyclicBarrier gate, AtomicInteger pid) {
        store.enter(ticket);
        try {
            store.bindCurrent(2);
            new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(status -> {
                pid.set(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                try {
                    gate.await(5, TimeUnit.SECONDS);
                } catch (Exception failure) {
                    throw new IllegalStateException("Synthetic case coordination failed", failure);
                }
                jdbc.queryForList("select id from report_quota_states where id=1 for update");
                var sampled = jdbc.queryForObject("select clock_timestamp()", Timestamp.class).toInstant();
                jdbc.update("update report_quota_states set last_observed_at=? where id=1", Timestamp.from(sampled));
                store.checkCase(2, 1, sampled);
                fixture.create(jdbc, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, true, false, Map.of());
            });
            return 201;
        } catch (ReportException failure) {
            return failure.getHttpStatus().value();
        } finally {
            store.leave();
            store.complete(ticket);
        }
    }

    private JdbcTemplate coordinated(CyclicBarrier gate, AtomicInteger pid) {
        JdbcTemplate target = spy(new JdbcTemplate(source));
        doAnswer(invocation -> {
            pid.set(target.queryForObject("select pg_backend_pid()", Integer.class));
            gate.await(5, TimeUnit.SECONDS);
            return invocation.callRealMethod();
        }).when(target).queryForList("select id from report_quota_states where id=1 for update");
        return target;
    }

    private int beginStatus(ReportQuotaAdmission store) {
        try {
            store.begin(false, "127.0.0.1");
            return 200;
        } catch (ReportException failure) {
            return failure.getHttpStatus().value();
        }
    }

    private int bindStatus(ReportQuotaAdmission store, ReportQuotaAdmission.Ticket ticket) {
        store.enter(ticket);
        try {
            store.bindCurrent(7);
            return 200;
        } catch (ReportException failure) {
            return failure.getHttpStatus().value();
        } finally {
            store.leave();
        }
    }

    private ReportQuotaPolicy.Scope otherInstance() {
        return new ReportQuotaPolicy.Scope(scope.epoch(), UUID.randomUUID(), scope.fingerprint(), scope.coverageStartedAt(), scope.minimumObservedAt());
    }

    private ReportQuotaAdmission store(ReportQuotaPolicy.Scope binding, JdbcTemplate template) {
        return new ReportQuotaAdmission(template, new DataSourceTransactionManager(source), () -> Optional.of(binding));
    }
}
