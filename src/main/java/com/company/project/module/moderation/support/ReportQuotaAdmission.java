package com.company.project.module.moderation.support;

import com.company.project.module.moderation.exception.ReportException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/** No activation flag: the default policy supplies no positive runtime scope. */
@Component
@RequiredArgsConstructor
public class ReportQuotaAdmission {
    public static final String PROFILE = "M03_TEST_01";
    private final JdbcTemplate jdbc;
    private final PlatformTransactionManager transactions;
    private final ReportQuotaPolicy policy;
    private final ThreadLocal<Ticket> current = new ThreadLocal<>();

    public boolean active() {
        return policy.scope().isPresent();
    }

    public Ticket begin(boolean write, String peer) {
        if (!List.of("127.0.0.1", "::1", "0:0:0:0:0:0:0:1").contains(peer)) {
            throw ReportException.storeUnavailable();
        }
        Ticket ticket = new Ticket(UUID.randomUUID(), scope(), write);
        int result = separate(() -> {
            Instant now = lock(ticket.scope());
            int attempt = consume(List.of(new Bucket("GLOBAL", 0, 600, 60), new Bucket("LOOPBACK_PEER", 0, 300, 30)), now);
            if (attempt != 0) {
                return attempt;
            }
            if (count("select 1 from report_quota_permits limit 16") >= 16) {
                return 429;
            }
            jdbc.update("insert into report_quota_permits(permit_id,instance_id,admitted_at,route_group) values(?,?,?,?)",
                    ticket.id(), ticket.scope().instanceId(), Timestamp.from(now), write ? "WRITE" : "READ");
            return 0;
        });
        accepted(result);
        return ticket;
    }

    public void enter(Ticket ticket) {
        if (current.get() != null) {
            throw new IllegalStateException("Nested Report admission");
        }
        current.set(ticket);
    }

    public void leave() {
        current.remove();
    }

    public void bindCurrent(long actor) {
        Ticket ticket = current.get();
        if (ticket == null || actor <= 0) {
            throw ReportException.storeUnavailable();
        }
        int result = separate(() -> {
            Instant now = lock(ticket.scope());
            permit(ticket, null);
            int attempt = consume(List.of(ticket.write() ? new Bucket("USER_WRITE", actor, 20, 5)
                    : new Bucket("USER_READ", actor, 60, 10)), now);
            if (attempt != 0) {
                return attempt;
            }
            if (count("select 1 from report_quota_permits where actor_id=? limit 4", actor) >= 4) {
                return 429;
            }
            jdbc.update("update report_quota_permits set actor_id=? where permit_id=? and instance_id=? and actor_id is null",
                    actor, ticket.id(), ticket.scope().instanceId());
            return 0;
        });
        accepted(result);
    }

    /** Invoked after the synchronous chain has actually returned, never from a timeout callback. */
    public void complete(Ticket ticket) {
        separate(() -> {
            lock(ticket.scope());
            permit(ticket, null, false);
            if (jdbc.update("delete from report_quota_permits where permit_id=? and instance_id=?", ticket.id(),
                    ticket.scope().instanceId()) != 1) {
                throw ReportException.storeUnavailable();
            }
            return 0;
        });
    }

    /** The caller holds domain locks and the quota singleton in the SAME case transaction. */
    public void checkCase(long actor, long clan, Instant now) {
        if (!active()) {
            return;
        }
        try {
            checkCaseInTransaction(actor, clan, now);
        } catch (RuntimeException failure) {
            throw translateStoreFailure(failure);
        }
    }

    public Instant admitCase(long actor, long clan, Supplier<Instant> clockUnderLock) {
        if (!active()) {
            return clockUnderLock.get();
        }
        try {
            prepareCaseTransaction();
            Instant now = clockUnderLock.get();
            checkCaseInTransaction(actor, clan, now);
            return now;
        } catch (RuntimeException failure) {
            throw translateStoreFailure(failure);
        }
    }

    private void prepareCaseTransaction() {
        if (active()) {
            if (!TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new IllegalStateException("Report case quota requires the domain transaction");
            }
            timeouts();
        }
    }

    private void checkCaseInTransaction(long actor, long clan, Instant now) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Report case quota requires the domain transaction");
        }
        Ticket ticket = current.get();
        if (ticket == null || !ticket.write()) {
            throw ReportException.storeUnavailable();
        }
        prepareCaseTransaction();
        jdbc.queryForList("select id from report_quota_states where id=1 for update");
        attest(ticket.scope());
        permit(ticket, actor);
        if (count("select 1 from reports where record_origin='MVP' and reporter_id=? and clan_id=? "
                + "and status in ('PENDING','REVIEWING') limit 3", actor, clan) >= 3
                || usage(now, Duration.ofHours(1), "actor_id=? and clan_id=?", 5, actor, clan) >= 5
                || usage(now, Duration.ofHours(24), "actor_id=? and clan_id=?", 10, actor, clan) >= 10
                || usage(now, Duration.ofHours(24), "actor_id=?", 20, actor) >= 20
                || usage(now, Duration.ofHours(24), "clan_id=?", 100, clan) >= 100
                || usage(now, Duration.ofHours(24), "1=1", 1000) >= 1000) {
            throw ReportException.quotaExceeded();
        }
        if (count("select 1 from report_quota_charges limit 100000") >= 100000) {
            throw ReportException.storeUnavailable();
        }
    }

    private long usage(Instant now, Duration window, String condition, int cap, Object... subject) {
        Object[] args = new Object[subject.length + 2];
        args[0] = Timestamp.from(now.minus(window));
        args[1] = Timestamp.from(now);
        System.arraycopy(subject, 0, args, 2, subject.length);
        return count("select 1 from report_quota_charges where admitted_at>? and admitted_at<=? and "
                + condition + " limit " + cap, args);
    }

    private Instant lock(ReportQuotaPolicy.Scope expected) {
        timeouts();
        jdbc.queryForList("select id from report_quota_states where id=1 for update");
        attest(expected);
        Instant previous = jdbc.queryForObject("select last_observed_at from report_quota_states where id=1", Timestamp.class).toInstant();
        Instant now = jdbc.queryForObject(postgres() ? "select clock_timestamp()" : "select current_timestamp", Timestamp.class).toInstant();
        if (now.isBefore(previous)) {
            throw ReportException.storeUnavailable();
        }
        jdbc.update("update report_quota_states set last_observed_at=? where id=1", Timestamp.from(now));
        return now;
    }

    private void attest(ReportQuotaPolicy.Scope expected) {
        ReportQuotaPolicy.Scope actual = scope();
        if (!actual.equals(expected)) {
            throw ReportException.storeUnavailable();
        }
        List<Boolean> matches = jdbc.query("select mode,scope_epoch,profile_id,profile_fingerprint,coverage_started_at,last_observed_at "
                + "from report_quota_states where id=1", (r, n) -> "TEST_ONLY".equals(r.getString(1))
                && expected.epoch().equals(r.getObject(2, UUID.class)) && PROFILE.equals(r.getString(3))
                && expected.fingerprint().equals(r.getString(4)) && r.getTimestamp(5) != null
                && expected.coverageStartedAt().equals(r.getTimestamp(5).toInstant())
                && !r.getTimestamp(6).toInstant().isBefore(expected.minimumObservedAt()));
        if (matches.size() != 1 || !matches.get(0)) {
            throw ReportException.storeUnavailable();
        }
        // No cleanup is installed: an uncharged MVP row means coverage was never reconciled.
        if (count("select 1 from reports r where record_origin='MVP' and not exists "
                + "(select 1 from report_quota_charges c where c.report_id=r.id) limit 1") != 0) {
            throw ReportException.storeUnavailable();
        }
    }

    private int consume(List<Bucket> specs, Instant now) {
        long missing = specs.stream().filter(b -> count("select 1 from report_quota_buckets where kind=? and subject_id=?",
                b.kind(), b.subject()) == 0).count();
        if (count("select 1 from report_quota_buckets limit 20000") + missing > 20000) {
            return 503;
        }
        List<Long> credits = specs.stream().map(b -> jdbc.query("select credit_units,refilled_at from report_quota_buckets "
                + "where kind=? and subject_id=?", (r, n) -> ReportQuotaTokens.refill(r.getLong(1), b.rate(), b.burst(),
                r.getTimestamp(2).toInstant(), now), b.kind(), b.subject()).stream().findFirst()
                .orElse((long) b.burst() * ReportQuotaTokens.TOKEN_UNITS)).toList();
        boolean allowed = credits.stream().allMatch(c -> c >= ReportQuotaTokens.TOKEN_UNITS);
        for (int i = 0; i < specs.size(); i++) {
            Bucket b = specs.get(i);
            long credit = credits.get(i) - (allowed ? ReportQuotaTokens.TOKEN_UNITS : 0);
            int changed = jdbc.update("update report_quota_buckets set credit_units=?,refilled_at=?,last_attempt_at=? "
                    + "where kind=? and subject_id=?", credit, Timestamp.from(now), Timestamp.from(now), b.kind(), b.subject());
            if (changed == 0) {
                jdbc.update("insert into report_quota_buckets(kind,subject_id,credit_units,refilled_at,last_attempt_at) values(?,?,?,?,?)",
                        b.kind(), b.subject(), credit, Timestamp.from(now), Timestamp.from(now));
            }
        }
        return allowed ? 0 : 429;
    }

    private void permit(Ticket ticket, Long actor) {
        permit(ticket, actor, true);
    }

    private void permit(Ticket ticket, Long actor, boolean checkActor) {
        List<Boolean> matches = jdbc.query("select actor_id,route_group from report_quota_permits where permit_id=? and instance_id=?",
                (r, n) -> (!checkActor || Objects.equals(actor, r.getObject(1, Long.class)))
                        && (ticket.write() ? "WRITE" : "READ").equals(r.getString(2)), ticket.id(), ticket.scope().instanceId());
        if (matches.size() != 1 || !matches.get(0)) {
            throw ReportException.storeUnavailable();
        }
    }

    private long count(String select, Object... args) {
        return Objects.requireNonNull(jdbc.queryForObject("select count(*) from (" + select + ") q", Long.class, args));
    }

    private ReportQuotaPolicy.Scope scope() {
        return policy.scope().orElseThrow(ReportException::storeUnavailable);
    }

    private boolean postgres() {
        return Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection ->
                "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())));
    }

    private void timeouts() {
        if (postgres()) {
            jdbc.execute("set local statement_timeout='3s'");
            jdbc.execute("set local lock_timeout='1s'");
        }
    }

    private <T> T separate(Supplier<T> work) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Report admission cannot suspend a domain transaction");
        }
        TransactionTemplate tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        try {
            return Objects.requireNonNull(tx.execute(status -> work.get()));
        } catch (RuntimeException failure) {
            throw translateStoreFailure(failure);
        }
    }

    private RuntimeException translateStoreFailure(RuntimeException failure) {
        if (failure instanceof CannotAcquireLockException || failure instanceof DataAccessResourceFailureException
                || failure instanceof QueryTimeoutException) {
            return ReportException.storeUnavailable();
        }
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && ("55P03".equals(sql.getSQLState()) || "57014".equals(sql.getSQLState())
                    || sql.getSQLState() != null && sql.getSQLState().startsWith("08"))) {
                return ReportException.storeUnavailable();
            }
        }
        return failure;
    }

    private void accepted(int result) {
        if (result == 429) {
            throw ReportException.quotaExceeded();
        }
        if (result != 0) {
            throw ReportException.storeUnavailable();
        }
    }

    public record Ticket(UUID id, ReportQuotaPolicy.Scope scope, boolean write) {
    }

    private record Bucket(String kind, long subject, int rate, int burst) {
    }
}
