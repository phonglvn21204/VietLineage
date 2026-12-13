package com.company.project.module.moderation;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.moderation.support.ReportTargetAccess;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

@Tag("postgres-concurrency")
class ReportPostgresApiConcurrencyTest extends ReportIntegrationFixture {
    @SpyBean private ReportTargetAccess access;
    @SpyBean private FamilyTreeAuthorization treeAuthority;
    @SpyBean private PlatformTransactionManager manager;
    @Autowired private JdbcTemplate jdbc;

    @BeforeAll
    static void ownedPostgres16Only() throws Exception {
        String url = System.getenv("DB_URL");
        assertThat(url).matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-z0-9_]+");
        assertThat(System.getenv("DB_USER")).isEqualTo("vl_donation01f");
        Path output = Path.of(System.getenv("DONATION01F_OUTPUT")).toRealPath();
        assertThat(output.startsWith(Path.of(System.getenv("TEMP")).toRealPath())).isTrue();
        assertThat(output.getFileName().toString()).startsWith("vietlineage-donation01f-");
        try (Connection connection = DriverManager.getConnection(url, System.getenv("DB_USER"), System.getenv("DB_PASS"));
                var statement = connection.createStatement();
                var result = statement.executeQuery("select current_setting('server_version_num')::integer,current_setting('data_directory')")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getInt(1)).isBetween(160000, 169999);
            assertThat(Path.of(result.getString(2)).toRealPath()).isEqualTo(output.resolve("pgdata").toRealPath());
        }
    }

    @Test
    void ownerQueueKeepsFilteredReceiptSnapshotAcrossReviewCommitAndRechecksCurrentProjection() throws Exception {
        pageSnapshotRace(manager, true);
    }

    @Test
    void twoStartsUseDifferentPhysicalTransactionsAndCommitOneTransition() throws Exception {
        long id = submit();
        Set<Integer> connections = simultaneousCallers(owner.getId());
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Map<String, Object> body = Map.of("expectedVersion", 0, "expectedTargetVersion", 0);
            var first = workers.submit(() -> http(owner, "POST", managed(id) + "/start-review", body));
            var second = workers.submit(() -> http(owner, "POST", managed(id) + "/start-review", body));
            assertThat(List.of(first.get(35, TimeUnit.SECONDS).status(), second.get(35, TimeUnit.SECONDS).status()))
                    .containsExactlyInAnyOrder(200, 409);
            assertThat(connections).hasSize(2);
            assertThat(report(id).getVersion()).isEqualTo(1);
            assertThat(history(id)).hasSize(2);
        } finally {
            stop(workers);
        }
    }

    @Test
    void simultaneousSameRequestReplaysAfterCommitWithoutDuplicateAuditOrHistory() throws Exception {
        Map<String, Object> body = createBody(memberTarget());
        Set<Integer> connections = simultaneousCallers(reader.getId());
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            var first = workers.submit(() -> http(reader, "POST", reportBase, body));
            var second = workers.submit(() -> http(reader, "POST", reportBase, body));
            HttpResult a = first.get(35, TimeUnit.SECONDS);
            HttpResult b = second.get(35, TimeUnit.SECONDS);
            assertThat(List.of(a.status(), b.status())).containsExactlyInAnyOrder(201, 200);
            assertThat(a.body().at("/data/id").longValue()).isEqualTo(b.body().at("/data/id").longValue());
            assertThat(connections).hasSize(2);
            assertThat(reportCount()).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from report_quota_charges where actor_id=?", Long.class,
                    reader.getId())).isEqualTo(1);
            assertThat(history(a.body().at("/data/id").longValue())).hasSize(1);
        } finally {
            stop(workers);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void userDeactivationAndReviewHonorCallerLockInBothCommitOrders(boolean revokeFirst) throws Exception {
        long id = submit();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger reviewer = new AtomicInteger();
        AtomicInteger revoker = new AtomicInteger();
        doAnswer(invocation -> {
            reviewer.set(pid());
            Object user = invocation.callRealMethod();
            if (!revokeFirst) {
                locked.countDown();
                await(release);
            }
            return user;
        }).when(access).caller(eq(owner.getId()));
        Runnable revoke = () -> tx(() -> {
            revoker.set(pid());
            User user = em.find(User.class, owner.getId(), LockModeType.PESSIMISTIC_WRITE);
            em.refresh(user);
            user.setStatus(UserStatus.INACTIVE);
            em.flush();
            if (revokeFirst) {
                locked.countDown();
                await(release);
            }
        });
        authorityRace(id, revokeFirst, locked, release, reviewer, revoker, revoke, revokeFirst ? 401 : 200);
        assertThat(report(id).getVersion()).isEqualTo(revokeFirst ? 0 : 1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void ownerTransferCannotWriteAfterRevocationOrReassignStartedContext(boolean revokeFirst) throws Exception {
        long id = submit();
        User replacement = newUser();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger reviewer = new AtomicInteger();
        AtomicInteger revoker = new AtomicInteger();
        doAnswer(invocation -> {
            reviewer.set(pid());
            Object clan = invocation.callRealMethod();
            if (!revokeFirst) {
                locked.countDown();
                await(release);
            }
            return clan;
        }).when(access).reviewerReader(eq(owner.getId()), eq(clan.getId()));
        Runnable revoke = () -> tx(() -> {
            revoker.set(pid());
            Clan current = em.find(Clan.class, clan.getId(), LockModeType.PESSIMISTIC_WRITE);
            em.refresh(current);
            current.setOwner(replacement);
            em.flush();
            if (revokeFirst) {
                locked.countDown();
                await(release);
            }
        });
        authorityRace(id, revokeFirst, locked, release, reviewer, revoker, revoke, revokeFirst ? 403 : 200);
        assertThat(report(id).getVersion()).isEqualTo(revokeFirst ? 0 : 1);
        if (!revokeFirst) {
            send(replacement, "POST", managed(id) + "/conclusion", rejection(1, 0), 403);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void realPrivacyHoldUsesTreeBoundaryBeforeOrAfterReviewWithoutRestoringContent(boolean domainFirst) throws Exception {
        long id = submit();
        JsonNode privacy = privacyRequest();
        referenceRace(id, domainFirst, () -> {
            send(owner, "POST", privacyBase() + "/" + privacy.path("id").longValue() + "/process", privacyBody(privacy, false), 200);
            return null;
        });
        receiptOnly(send(reader, "GET", own(id), null, 200).path("data"));
        assertThat(report(id).getDescription()).isEqualTo(REPORT_TEXT);
        assertThat(members.findById(member.getId()).orElseThrow().isErasurePending()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void realMergeAndReviewKeepOriginalCanonicalIdAndNeverRedirect(boolean domainFirst) throws Exception {
        long id = submit();
        FamilyMember target = newMember(tree, "Synthetic destination");
        Map<String, Object> merge = mergeBody(target);
        referenceRace(id, domainFirst, () -> {
            send(owner, "POST", treeBase() + "/merge", merge, 200);
            return null;
        });
        receiptOnly(send(reader, "GET", own(id), null, 200).path("data"));
        assertThat(report(id).getTargetId()).isEqualTo(member.getId()).isNotEqualTo(target.getId());
    }

    private Set<Integer> simultaneousCallers(Long userId) {
        CyclicBarrier barrier = new CyclicBarrier(2);
        AtomicInteger calls = new AtomicInteger();
        Set<Integer> connections = ConcurrentHashMap.newKeySet();
        doAnswer(invocation -> {
            Object result = invocation.callRealMethod();
            if (calls.getAndIncrement() < 2) {
                connections.add(pid());
                barrier.await(20, TimeUnit.SECONDS);
            }
            return result;
        }).when(access).caller(eq(userId));
        return connections;
    }

    private void authorityRace(long id, boolean revokeFirst, CountDownLatch locked, CountDownLatch release,
            AtomicInteger reviewer, AtomicInteger revoker, Runnable revoke, int expectedStatus) throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            if (revokeFirst) {
                var mutation = workers.submit(revoke);
                assertThat(locked.await(20, TimeUnit.SECONDS)).isTrue();
                var command = workers.submit(() -> http(owner, "POST", managed(id) + "/start-review",
                        Map.of("expectedVersion", 0, "expectedTargetVersion", 0)));
                blocked(reviewer, revoker);
                release.countDown();
                mutation.get(35, TimeUnit.SECONDS);
                assertThat(command.get(35, TimeUnit.SECONDS).status()).isEqualTo(expectedStatus);
            } else {
                var command = workers.submit(() -> http(owner, "POST", managed(id) + "/start-review",
                        Map.of("expectedVersion", 0, "expectedTargetVersion", 0)));
                assertThat(locked.await(20, TimeUnit.SECONDS)).isTrue();
                var mutation = workers.submit(revoke);
                blocked(revoker, reviewer);
                release.countDown();
                assertThat(command.get(35, TimeUnit.SECONDS).status()).isEqualTo(expectedStatus);
                mutation.get(35, TimeUnit.SECONDS);
            }
            assertThat(reviewer.get()).isPositive().isNotEqualTo(revoker.get());
        } finally {
            release.countDown();
            stop(workers);
        }
    }

    private void referenceRace(long id, boolean domainFirst, Callable<Void> mutation) throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger reviewer = new AtomicInteger();
        AtomicInteger domain = new AtomicInteger();
        AtomicInteger treeCalls = new AtomicInteger();
        // Review can now wait at clan authority before reaching the target/tree hook.
        doAnswer(invocation -> {
            reviewer.set(pid());
            return invocation.callRealMethod();
        }).when(access).reviewerReader(eq(owner.getId()), eq(clan.getId()));
        doAnswer(invocation -> {
            reviewer.set(pid());
            Object target = invocation.callRealMethod();
            if (!domainFirst && treeCalls.get() == 0) {
                locked.countDown();
                await(release);
            }
            return target;
        }).when(access).current(eq(owner.getId()), any());
        doAnswer(invocation -> {
            domain.set(pid());
            Object tree = invocation.callRealMethod();
            if (domainFirst && treeCalls.getAndIncrement() == 0) {
                locked.countDown();
                await(release);
            }
            return tree;
        }).when(treeAuthority).lockTreeForWrite(eq(tree.getId()));
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            if (domainFirst) {
                var writer = workers.submit(mutation);
                assertThat(locked.await(20, TimeUnit.SECONDS)).isTrue();
                var command = workers.submit(() -> http(owner, "POST", managed(id) + "/start-review",
                        Map.of("expectedVersion", 0, "expectedTargetVersion", 0)));
                blocked(reviewer, domain);
                release.countDown();
                writer.get(35, TimeUnit.SECONDS);
                assertThat(command.get(35, TimeUnit.SECONDS).status()).isEqualTo(409);
            } else {
                var command = workers.submit(() -> http(owner, "POST", managed(id) + "/start-review",
                        Map.of("expectedVersion", 0, "expectedTargetVersion", 0)));
                assertThat(locked.await(20, TimeUnit.SECONDS)).isTrue();
                var writer = workers.submit(mutation);
                blocked(domain, reviewer);
                release.countDown();
                assertThat(command.get(35, TimeUnit.SECONDS).status()).isEqualTo(200);
                writer.get(35, TimeUnit.SECONDS);
            }
            assertThat(reviewer.get()).isPositive().isNotEqualTo(domain.get());
            assertThat(report(id).getVersion()).isEqualTo(domainFirst ? 0 : 1);
            assertThat(history(id)).hasSize(domainFirst ? 1 : 2);
        } finally {
            release.countDown();
            stop(workers);
        }
    }

    private int pid() {
        return jdbc.queryForObject("select pg_backend_pid()", Integer.class);
    }

    private void blocked(AtomicInteger waiter, AtomicInteger holder) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < deadline) {
            if (waiter.get() > 0 && holder.get() > 0 && Boolean.TRUE.equals(jdbc.queryForObject(
                    "select ?=any(pg_blocking_pids(?))", Boolean.class, holder.get(), waiter.get()))) {
                return;
            }
            Thread.onSpinWait();
        }
        throw new AssertionError("Expected an observed PostgreSQL lock wait between owned transactions");
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(25, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(error);
        }
    }

    private static void stop(ExecutorService workers) throws InterruptedException {
        workers.shutdownNow();
        assertThat(workers.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
    }
}
