package com.company.project.module.moderation;

import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaPolicy;
import com.company.project.module.moderation.support.ReportQuotaTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

/** Minimal SQL fixtures test adapter decisions; they do not emulate PostgreSQL triggers. */
class ReportQuotaAdmissionTest {
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private ReportQuotaAdmission admission;
    private ReportQuotaPolicy.Scope scope;
    private Instant now;

    @BeforeEach
    void isolatedDecisionFixture() {
        var source = new DriverManagerDataSource("jdbc:h2:mem:quota-" + UUID.randomUUID()
                + ";DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = spy(new JdbcTemplate(source));
        var manager = new DataSourceTransactionManager(source);
        tx = new TransactionTemplate(manager);
        now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        doReturn(Timestamp.from(now)).when(jdbc).queryForObject("select current_timestamp", Timestamp.class);
        Instant coverage = now.minusSeconds(3 * 86400);
        scope = new ReportQuotaPolicy.Scope(UUID.randomUUID(), UUID.randomUUID(), "a".repeat(64), coverage, coverage);
        admission = new ReportQuotaAdmission(jdbc, manager, () -> Optional.of(scope));
        for (String sql : List.of(
                "create table report_quota_states(id smallint primary key,mode varchar,scope_epoch uuid,profile_id varchar,"
                        + "profile_fingerprint varchar,coverage_started_at timestamp with time zone,last_observed_at timestamp with time zone)",
                "create table report_quota_buckets(kind varchar,subject_id bigint,credit_units bigint,refilled_at timestamp with time zone,"
                        + "last_attempt_at timestamp with time zone,primary key(kind,subject_id))",
                "create table report_quota_permits(permit_id uuid primary key,instance_id uuid,actor_id bigint,"
                        + "admitted_at timestamp with time zone,route_group varchar)",
                "create table reports(id bigint primary key,record_origin varchar,reporter_id bigint,clan_id bigint,status varchar)",
                "create table report_quota_charges(report_id bigint primary key,actor_id bigint,clan_id bigint,admitted_at timestamp with time zone)")) {
            jdbc.execute(sql);
        }
        jdbc.update("insert into report_quota_states values(1,'TEST_ONLY',?,?,?,?,?)", scope.epoch(), ReportQuotaAdmission.PROFILE,
                scope.fingerprint(), Timestamp.from(coverage), Timestamp.from(coverage));
    }

    @Test
    void preAuthCommitsBeforeWorkAndDomainRollbackDoesNotRefundAttempts() {
        var ticket = admission.begin(true, "127.0.0.1");
        admission.enter(ticket);
        try {
            admission.bindCurrent(7);
            tx.executeWithoutResult(status -> {
                assertThat(count("report_quota_permits")).isEqualTo(1);
                admission.checkCase(7, 9, now);
                status.setRollbackOnly();
            });
            assertThat(credit("USER_WRITE", 7)).isEqualTo(4 * ReportQuotaTokens.TOKEN_UNITS);
            assertThat(count("report_quota_charges")).isZero();
        } finally {
            admission.leave();
            admission.complete(ticket);
        }
        assertThat(count("report_quota_permits")).isZero();
    }

    @Test
    void exhaustedPeerAndGlobalBucketsAreNotPartiallyCharged() {
        List<ReportQuotaAdmission.Ticket> work = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            work.add(admission.begin(false, "127.0.0.1"));
        }
        quota(() -> admission.begin(false, "127.0.0.1"));
        assertThat(count("report_quota_permits")).isEqualTo(16);
        work.forEach(admission::complete);
        for (int i = 0; i < 13; i++) {
            admission.complete(admission.begin(false, "127.0.0.1"));
        }
        long globalBefore = credit("GLOBAL", 0);
        quota(() -> admission.begin(false, "127.0.0.1"));
        assertThat(credit("GLOBAL", 0)).isGreaterThanOrEqualTo(globalBefore);
        assertThat(count("report_quota_permits")).isZero();
    }

    @Test
    void perUserFourSlotsBindOnceAndOnlyOwnerInstanceCanComplete() {
        List<ReportQuotaAdmission.Ticket> work = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            var ticket = admission.begin(false, "127.0.0.1");
            work.add(ticket);
            admission.enter(ticket);
            try {
                if (i < 4) {
                    admission.bindCurrent(7);
                    unavailable(() -> admission.bindCurrent(7));
                } else {
                    quota(() -> admission.bindCurrent(7));
                }
            } finally {
                admission.leave();
            }
        }
        assertThat(jdbc.queryForObject("select count(*) from report_quota_permits where actor_id=7", Long.class)).isEqualTo(4);
        var first = work.get(0);
        var foreign = new ReportQuotaPolicy.Scope(scope.epoch(), UUID.randomUUID(), scope.fingerprint(),
                scope.coverageStartedAt(), scope.minimumObservedAt());
        var other = new ReportQuotaAdmission(jdbc, tx.getTransactionManager(), () -> Optional.of(foreign));
        unavailable(() -> other.complete(new ReportQuotaAdmission.Ticket(first.id(), foreign, false)));
        assertThat(count("report_quota_permits")).isEqualTo(5);
        work.forEach(admission::complete);
        unavailable(() -> admission.complete(first));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLOSED", "fingerprint", "epoch", "coverage", "watermark", "missing-charge", "backward"})
    void badRevisionCoverageOrClockFailsClosed(String fault) {
        switch (fault) {
            case "CLOSED" -> jdbc.update("update report_quota_states set mode='CLOSED'");
            case "fingerprint" -> jdbc.update("update report_quota_states set profile_fingerprint=?", "b".repeat(64));
            case "epoch" -> jdbc.update("update report_quota_states set scope_epoch=?", UUID.randomUUID());
            case "coverage" -> jdbc.update("update report_quota_states set coverage_started_at=null");
            case "watermark" -> jdbc.update("update report_quota_states set last_observed_at=?", Timestamp.from(scope.minimumObservedAt().minusSeconds(1)));
            case "missing-charge" -> jdbc.update("insert into reports values(1,'MVP',7,9,'PENDING')");
            case "backward" -> jdbc.update("update report_quota_states set last_observed_at=?", Timestamp.from(now.plusSeconds(3600)));
            default -> throw new AssertionError();
        }
        unavailable(() -> admission.begin(false, "127.0.0.1"));
        assertThat(count("report_quota_permits")).isZero();
        assertThat(count("report_quota_buckets")).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"hour", "actor-clan-day", "actor-day", "clan-day", "global-day"})
    void eachCommittedRollingScopeIsEnforced(String scopeName) {
        int cap = switch (scopeName) { case "hour" -> 5; case "actor-clan-day" -> 10;
            case "actor-day" -> 20; case "clan-day" -> 100; default -> 1000; };
        for (int i = 1; i <= cap; i++) {
            long actor = scopeName.equals("clan-day") || scopeName.equals("global-day") ? 1000 + i : 7;
            long clan = scopeName.equals("actor-day") || scopeName.equals("global-day") ? 1000 + i : 9;
            charge(i, actor, clan, now.minusSeconds(scopeName.equals("hour") ? 10 : 7200), "REJECTED");
        }
        withBound(() -> quota(() -> tx.executeWithoutResult(status -> admission.checkCase(7, 9, now))));
        assertThat(count("report_quota_charges")).isEqualTo(cap);
    }

    @Test
    void exactLowerBoundaryIsExcludedAndOneMicrosecondInsideIsIncluded() {
        for (int i = 1; i <= 5; i++) {
            charge(i, 7, 9, now.minusSeconds(3600), "REJECTED");
        }
        withBound(() -> {
            tx.executeWithoutResult(status -> admission.checkCase(7, 9, now));
            quota(() -> tx.executeWithoutResult(status -> admission.checkCase(7, 9, now.minusNanos(1000))));
        });
    }

    @Test
    void openCapStillAppliesWhenAllChargesAreOlderThanRetention() {
        for (int i = 1; i <= 3; i++) {
            charge(i, 7, 9, now.minusSeconds(49 * 3600), i == 3 ? "REVIEWING" : "PENDING");
        }
        withBound(() -> quota(() -> tx.executeWithoutResult(status -> admission.checkCase(7, 9, now))));
    }

    @Test
    void keyCapacityDoesNotEvictLiveBudgetOrBecomeQuota429() {
        jdbc.execute("insert into report_quota_buckets select 'USER_READ',x,600000000,current_timestamp,current_timestamp from system_range(1,20000)");
        unavailable(() -> admission.begin(false, "127.0.0.1"));
        assertThat(count("report_quota_buckets")).isEqualTo(20000);
        assertThat(count("report_quota_permits")).isZero();
    }

    @Test
    void admissionAndCompletionCannotSuspendDomainTransactions() {
        var ticket = admission.begin(false, "127.0.0.1");
        tx.executeWithoutResult(status -> {
            assertThatThrownBy(() -> admission.begin(false, "127.0.0.1")).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> admission.complete(ticket)).isInstanceOf(IllegalStateException.class);
        });
        assertThat(count("report_quota_permits")).isEqualTo(1);
        admission.complete(ticket);
    }

    @Test
    void storeProgrammingErrorIsNotConvertedToQuotaOrAvailabilityError() {
        jdbc.execute("drop table report_quota_buckets");
        assertThatThrownBy(() -> admission.begin(false, "127.0.0.1")).isInstanceOf(BadSqlGrammarException.class);
    }

    @Test
    void ledgerLockVendorTimeoutIsUnavailableButUnrelatedCallbackFailureIsUnchanged() {
        withBound(() -> {
            unavailable(() -> tx.executeWithoutResult(status -> admission.admitCase(7, 9, () -> {
                throw new IllegalStateException("Synthetic lock failure", new SQLException("Synthetic", "55P03"));
            })));
            assertThatThrownBy(() -> tx.executeWithoutResult(status -> admission.admitCase(7, 9, () -> {
                throw new IllegalArgumentException("Synthetic unrelated failure");
            }))).isInstanceOf(IllegalArgumentException.class);
        });
    }

    @Test
    void nonLoopbackPeerCannotActivateSyntheticAdmission() {
        unavailable(() -> admission.begin(false, "192.0.2.1"));
        assertThat(count("report_quota_buckets")).isZero();
    }

    @Test
    void inactivePolicyDoesNotChargeCasesAndUsesTheCallerClock() {
        var inactive = new ReportQuotaAdmission(jdbc, tx.getTransactionManager(), Optional::empty);
        assertThat(inactive.active()).isFalse();
        inactive.checkCase(7, 9, now);
        assertThat(inactive.admitCase(7, 9, () -> now)).isEqualTo(now);
        assertThat(count("report_quota_permits")).isZero();
        assertThat(count("report_quota_charges")).isZero();
    }

    @Test
    void currentTicketMustBeBoundOnceAndHaveAValidActorAndWriteRoute() {
        unavailable(() -> admission.bindCurrent(7));
        var ticket = admission.begin(false, "::1");
        admission.enter(ticket);
        try {
            assertThatThrownBy(() -> admission.enter(ticket)).isInstanceOf(IllegalStateException.class);
            unavailable(() -> admission.bindCurrent(0));
            admission.bindCurrent(7);
            unavailable(() -> tx.executeWithoutResult(status -> admission.checkCase(7, 9, now)));
        } finally {
            admission.leave();
            admission.complete(ticket);
        }
        assertThat(count("report_quota_permits")).isZero();
    }

    @Test
    void caseAdmissionCannotUseASeparateTransactionOrAnUnboundWriteTicket() {
        assertThatThrownBy(() -> admission.admitCase(7, 9, () -> now))
                .isInstanceOf(IllegalStateException.class);
        var ticket = admission.begin(true, "0:0:0:0:0:0:0:1");
        admission.enter(ticket);
        try {
            assertThatThrownBy(() -> admission.checkCase(7, 9, now))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> admission.admitCase(7, 9, () -> now))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            admission.leave();
            admission.complete(ticket);
        }
    }

    private void withBound(Runnable work) {
        var ticket = admission.begin(true, "127.0.0.1");
        admission.enter(ticket);
        try {
            admission.bindCurrent(7);
            work.run();
        } finally {
            admission.leave();
            admission.complete(ticket);
        }
    }

    private void charge(long id, long actor, long clan, Instant at, String status) {
        jdbc.update("insert into reports values(?,'MVP',?,?,?)", id, actor, clan, status);
        jdbc.update("insert into report_quota_charges values(?,?,?,?)", id, actor, clan, Timestamp.from(at));
    }

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }

    private long credit(String kind, long subject) {
        return jdbc.queryForObject("select credit_units from report_quota_buckets where kind=? and subject_id=?", Long.class, kind, subject);
    }

    private void quota(Runnable work) {
        assertThatThrownBy(work::run).isInstanceOfSatisfying(ReportException.class,
                e -> assertThat(e.getHttpStatus().value()).isEqualTo(429));
    }

    private void unavailable(Runnable work) {
        assertThatThrownBy(work::run).isInstanceOfSatisfying(ReportException.class,
                e -> assertThat(e.getHttpStatus().value()).isEqualTo(503));
    }
}
