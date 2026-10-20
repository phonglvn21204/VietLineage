package com.company.project.module.website;

import com.company.project.module.website.support.WebsiteAccessLimiter;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

@Tag("postgres-concurrency")
class WebsiteSharingPostgresConcurrencyTest extends WebsiteSharingFixture {
    @Autowired private JdbcTemplate jdbc;

    private void nativeOnly() {
        assertThat(jdbc.queryForObject("select current_setting('server_version_num')::integer", Integer.class)).isBetween(160000, 169999);
    }

    @Test
    void oneRemainingCodeUseHasExactlyOneCommittedGrantOnTwoConnections() throws Exception {
        nativeOnly();
        site("PROTECTED");
        JsonNode c = code(1);
        CyclicBarrier barrier = new CyclicBarrier(2);
        Set<Integer> connections = ConcurrentHashMap.newKeySet();
        doAnswer(invocation -> {
            connections.add(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
            barrier.await(15, TimeUnit.SECONDS);
            return lockWebsiteRow();
        }).when(websites).lockId(eq(clan.getId()));
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            var a = workers.submit(() -> guestHttp("POST", guest() + "/access", Map.of("code", c.path("code").asText())));
            var b = workers.submit(() -> guestHttp("POST", guest() + "/access", Map.of("code", c.path("code").asText())));
            assertThat(List.of(a.get(30, TimeUnit.SECONDS).status(), b.get(30, TimeUnit.SECONDS).status())).containsExactlyInAnyOrder(200, 404);
            assertThat(connections).hasSize(2);
            long codeId = c.at("/metadata/id").asLong();
            assertThat(codes.findById(codeId).orElseThrow().getUsedCount()).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from website_access_grants where access_code_id=?", Long.class, codeId)).isEqualTo(1);
            assertThat(budgets.findById(0).orElseThrow().getAttempts()).isEqualTo(2);
        } finally {
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"exchange-revoke", "revoke-exchange", "exchange-unpublish", "unpublish-exchange"})
    void exchangeAndStopSerializeInBothCommitOrders(String order) throws Exception {
        nativeOnly();
        JsonNode w = site("PROTECTED");
        JsonNode c = code(2);
        long id = c.at("/metadata/id").asLong();
        boolean exchangeFirst = order.startsWith("exchange-");
        boolean revoke = order.contains("revoke");
        CountDownLatch firstLocked = new CountDownLatch(1);
        CountDownLatch secondAttempted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger sequence = new AtomicInteger();
        Set<Integer> connections = ConcurrentHashMap.newKeySet();
        doAnswer(invocation -> {
            int position = sequence.incrementAndGet();
            connections.add(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
            if (position == 1) {
                Object result = lockWebsiteRow();
                firstLocked.countDown();
                assertThat(release.await(15, TimeUnit.SECONDS)).isTrue();
                return result;
            }
            secondAttempted.countDown();
            return lockWebsiteRow();
        }).when(websites).lockId(eq(clan.getId()));
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Callable<SharingResult> exchange = () -> guestHttp("POST", guest() + "/access", Map.of("code", c.path("code").asText()));
            Callable<SharingResult> stop = () -> {
                var result = http(owner, "POST", web() + (revoke ? "/access-codes/" + id + "/revoke" : "/unpublish"),
                        Map.of("version", revoke ? 0 : w.path("version").asLong()));
                return new SharingResult(result.status(), result.body());
            };
            var first = workers.submit(exchangeFirst ? exchange : stop);
            assertThat(firstLocked.await(15, TimeUnit.SECONDS)).isTrue();
            var second = workers.submit(exchangeFirst ? stop : exchange);
            assertThat(secondAttempted.await(15, TimeUnit.SECONDS)).isTrue();
            release.countDown();
            SharingResult a = first.get(30, TimeUnit.SECONDS);
            SharingResult b = second.get(30, TimeUnit.SECONDS);
            assertThat(a.status()).isEqualTo(200);
            assertThat(b.status()).isEqualTo(exchangeFirst ? (revoke ? 409 : 200) : 404);
            assertThat(connections).hasSize(2);
            if (exchangeFirst && revoke) {
                send(owner, "POST", web() + "/access-codes/" + id + "/revoke", Map.of("version", 1), 200);
            }
            if (exchangeFirst) {
                guestCall("GET", "", a.body().at("/data/accessToken").asText(), null, 404);
            }
            assertThat(codes.findById(id).orElseThrow().getUsedCount()).isEqualTo(exchangeFirst ? 1 : 0);
        } finally {
            release.countDown();
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void twoLimiterInstancesShareTheSameCommittedDatabaseBudget() throws Exception {
        nativeOnly();
        WebsiteAccessLimiter a = new WebsiteAccessLimiter(sharingPolicy, clock, budgets, transactions, em);
        WebsiteAccessLimiter b = new WebsiteAccessLimiter(sharingPolicy, clock, budgets, transactions, em);
        CyclicBarrier barrier = new CyclicBarrier(2);
        Set<Integer> connections = ConcurrentHashMap.newKeySet();
        doAnswer(invocation -> {
            connections.add(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
            barrier.await(15, TimeUnit.SECONDS);
            return jdbc.query("select id from website_access_budgets where id=? for update",
                    rows -> rows.next() ? Optional.of(rows.getInt(1)) : Optional.empty(), 0);
        }).when(budgets).lockId(eq(0));
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            var fa = workers.submit(() -> { a.consume("127.0.0.1"); return true; });
            var fb = workers.submit(() -> { b.consume("127.0.0.1"); return true; });
            assertThat(fa.get(30, TimeUnit.SECONDS) && fb.get(30, TimeUnit.SECONDS)).isTrue();
            assertThat(connections).hasSize(2);
            assertThat(budgets.findById(0).orElseThrow().getAttempts()).isEqualTo(2);
            assertThat(budgets.count()).isEqualTo(129);
        } finally {
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private Optional<Long> lockWebsiteRow() {
        // Spring Data @Query methods are abstract; the spy bridge must execute the original locking SQL.
        return jdbc.query("select id from clan_websites where clan_id=? for update",
                rows -> rows.next() ? Optional.of(rows.getLong(1)) : Optional.empty(), clan.getId());
    }
}
