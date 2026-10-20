package com.company.project.module.website;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.website.enums.PostStatus;
import com.company.project.module.website.repository.PostRepository;
import com.company.project.module.website.support.WebsiteAuthorization;
import jakarta.persistence.LockModeType;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

@Tag("postgres-concurrency")
class PostPostgresConcurrencyTest extends EventIntegrationFixture {
    @SpyBean private WebsiteAuthorization authority;
    @Autowired private PostRepository posts;
    @Autowired private JdbcTemplate jdbc;

    private String web() {
        return "/api/v1/clans/" + clan.getId() + "/website";
    }

    private JsonNode create() throws Exception {
        send(owner, "POST", web(), Map.of("slug", "race-" + UUID.randomUUID(), "title", "Synthetic", "description", "Synthetic"), 201);
        return send(owner, "POST", web() + "/posts", Map.of("slug", "race-post", "title", "Synthetic", "content", "Synthetic"), 201).path("data");
    }

    private Set<Integer> barrier() {
        assertThat(jdbc.queryForObject("select current_setting('server_version_num')::integer", Integer.class)).isBetween(160000, 169999);
        CyclicBarrier barrier = new CyclicBarrier(2);
        Set<Integer> connections = ConcurrentHashMap.newKeySet();
        doAnswer(invocation -> {
            Object result = invocation.callRealMethod();
            connections.add(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
            barrier.await(15, TimeUnit.SECONDS);
            return result;
        }).when(authority).owner(anyLong(), eq(clan.getId()), eq(true));
        return connections;
    }

    @Test
    void twoPatchSameVersionHaveOneCommittedWinnerWithoutLostUpdate() throws Exception {
        JsonNode p = create();
        String path = web() + "/posts/" + p.path("id").asLong();
        Set<Integer> connections = barrier();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            var a = workers.submit(() -> http(owner, "PATCH", path, Map.of("version", 0, "title", "Winner A")));
            var b = workers.submit(() -> http(owner, "PATCH", path, Map.of("version", 0, "title", "Winner B")));
            HttpResult ra = a.get(30, TimeUnit.SECONDS);
            HttpResult rb = b.get(30, TimeUnit.SECONDS);
            assertThat(List.of(ra.status(), rb.status())).containsExactlyInAnyOrder(200, 409);
            assertThat(connections).hasSize(2);
            var row = posts.findById(p.path("id").asLong()).orElseThrow();
            assertThat(row.getVersion()).isEqualTo(1);
            assertThat(row.getTitle()).isEqualTo((ra.status() == 200 ? ra : rb).body().at("/data/title").asText());
        } finally {
            stop(workers);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"publish-patch", "delete-patch", "publish-delete"})
    void lifecycleRacesKeepOneMutationAndLegalState(String pair) throws Exception {
        JsonNode p = create();
        String path = web() + "/posts/" + p.path("id").asLong();
        Set<Integer> connections = barrier();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            var a = workers.submit(() -> pair.startsWith("publish")
                    ? http(owner, "POST", path + "/publish", Map.of("version", 0, "acknowledgeAudienceDisclosure", true))
                    : http(owner, "DELETE", path + "?version=0", null));
            var b = workers.submit(() -> pair.endsWith("patch")
                    ? http(owner, "PATCH", path, Map.of("version", 0, "title", "Changed"))
                    : http(owner, "DELETE", path + "?version=0", null));
            HttpResult ra = a.get(30, TimeUnit.SECONDS);
            HttpResult rb = b.get(30, TimeUnit.SECONDS);
            assertThat(connections).hasSize(2);
            var row = posts.findById(p.path("id").asLong()).orElseThrow();
            assertThat(row.getVersion()).isEqualTo(1);
            if (row.getStatus() == PostStatus.DELETED) {
                assertThat(List.of(ra.status(), rb.status())).containsExactlyInAnyOrder(204, 404);
            } else {
                assertThat(List.of(ra.status(), rb.status())).containsExactlyInAnyOrder(200, 409);
                assertThat(row.getStatus()).isIn(PostStatus.DRAFT, PostStatus.PUBLISHED);
            }
        } finally {
            stop(workers);
        }
    }

    @Test
    void concurrentSameSlugIsBlockedByNativeUniqueAndRollbackKeepsOneRow() throws Exception {
        create();
        Set<Integer> connections = barrier();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            var a = workers.submit(() -> http(owner, "POST", web() + "/posts", Map.of("slug", "same-slug", "title", "A", "content", "Synthetic")));
            var b = workers.submit(() -> http(owner, "POST", web() + "/posts", Map.of("slug", "same-slug", "title", "B", "content", "Synthetic")));
            assertThat(List.of(a.get(30, TimeUnit.SECONDS).status(), b.get(30, TimeUnit.SECONDS).status())).containsExactlyInAnyOrder(201, 409);
            assertThat(connections).hasSize(2);
            assertThat(jdbc.queryForObject("select count(*) from posts p join clan_websites w on w.id=p.website_id where w.clan_id=? and p.slug='same-slug'",
                    Long.class, clan.getId())).isEqualTo(1);
        } finally {
            stop(workers);
        }
    }

    @Test
    void postPreparationConcurrentWithSiteUnpublishNeverLeavesReaderVisibleContent() throws Exception {
        JsonNode p = create();
        JsonNode w = send(owner, "GET", web(), null, 200).path("data");
        JsonNode published = send(owner, "POST", web() + "/publish", Map.of("version", w.path("version").asLong(),
                "acknowledgeAudienceDisclosure", true), 200).path("data");
        Set<Integer> connections = barrier();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            var a = workers.submit(() -> http(owner, "POST", web() + "/posts/" + p.path("id").asLong() + "/publish",
                    Map.of("version", 0, "acknowledgeAudienceDisclosure", true)));
            var b = workers.submit(() -> http(owner, "POST", web() + "/unpublish", Map.of("version", published.path("version").asLong())));
            assertThat(List.of(a.get(30, TimeUnit.SECONDS).status(), b.get(30, TimeUnit.SECONDS).status())).containsOnly(200).hasSize(2);
            assertThat(connections).hasSize(2);
            send(reader, "GET", web() + "/content/posts", null, 404);
            send(reader, "GET", web() + "/content/posts/race-post", null, 404);
            assertThat(posts.findById(p.path("id").asLong()).orElseThrow().getStatus()).isEqualTo(PostStatus.PUBLISHED);
        } finally {
            stop(workers);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void ownerRevocationAndPostWriteRespectAuthorityLocksInBothOrders(boolean revokeFirst) throws Exception {
        JsonNode p = create();
        var replacement = newUser();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger writerPid = new AtomicInteger();
        AtomicInteger revokerPid = new AtomicInteger();
        doAnswer(invocation -> {
            writerPid.set(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
            Object result = invocation.callRealMethod();
            if (!revokeFirst) {
                locked.countDown();
                assertThat(release.await(20, TimeUnit.SECONDS)).isTrue();
            }
            return result;
        }).when(authority).owner(eq(owner.getId()), eq(clan.getId()), eq(true));
        Runnable revoke = () -> tx(() -> {
            revokerPid.set(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
            Clan current = em.find(Clan.class, clan.getId(), LockModeType.PESSIMISTIC_WRITE);
            em.refresh(current);
            current.setOwner(replacement);
            em.flush();
            if (revokeFirst) {
                locked.countDown();
                try {
                    assertThat(release.await(20, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
            }
        });
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            if (revokeFirst) {
                var r = workers.submit(revoke);
                assertThat(locked.await(20, TimeUnit.SECONDS)).isTrue();
                var w = workers.submit(() -> http(owner, "PATCH", web() + "/posts/" + p.path("id").asLong(), Map.of("version", 0, "title", "Changed")));
                blocked(writerPid, revokerPid);
                release.countDown();
                r.get(30, TimeUnit.SECONDS);
                assertThat(w.get(30, TimeUnit.SECONDS).status()).isEqualTo(403);
            } else {
                var w = workers.submit(() -> http(owner, "PATCH", web() + "/posts/" + p.path("id").asLong(), Map.of("version", 0, "title", "Changed")));
                assertThat(locked.await(20, TimeUnit.SECONDS)).isTrue();
                var r = workers.submit(revoke);
                blocked(revokerPid, writerPid);
                release.countDown();
                assertThat(w.get(30, TimeUnit.SECONDS).status()).isEqualTo(200);
                r.get(30, TimeUnit.SECONDS);
            }
            assertThat(writerPid.get()).isNotEqualTo(revokerPid.get());
            assertThat(posts.findById(p.path("id").asLong()).orElseThrow().getVersion()).isEqualTo(revokeFirst ? 0 : 1);
            send(owner, "PATCH", web() + "/posts/" + p.path("id").asLong(), Map.of("version", 1, "title", "Former owner"), 403);
        } finally {
            release.countDown();
            stop(workers);
        }
    }

    private void blocked(AtomicInteger waiting, AtomicInteger holding) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (System.nanoTime() < deadline) {
            if (waiting.get() > 0 && holding.get() > 0 && Boolean.TRUE.equals(jdbc.queryForObject(
                    "select ?=any(pg_blocking_pids(?))", Boolean.class, holding.get(), waiting.get()))) {
                return;
            }
            Thread.onSpinWait();
        }
        throw new AssertionError("Expected independent PostgreSQL authority-lock contention");
    }

    private void stop(ExecutorService workers) throws InterruptedException {
        workers.shutdownNow();
        assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
    }
}
