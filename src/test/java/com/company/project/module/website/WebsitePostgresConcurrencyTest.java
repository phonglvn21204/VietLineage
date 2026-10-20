package com.company.project.module.website;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.support.WebsiteAuthorization;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

@Tag("postgres-concurrency")
class WebsitePostgresConcurrencyTest extends EventIntegrationFixture {
    @SpyBean private WebsiteAuthorization authority;
    @Autowired private ClanWebsiteRepository websites;
    @Autowired private JdbcTemplate jdbc;

    private String web() {
        return "/api/v1/clans/" + clan.getId() + "/website";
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
    void twoPatchSameVersionHaveOneWinnerOnIndependentConnections() throws Exception {
        var created = send(owner, "POST", web(), Map.of("slug", "race-" + UUID.randomUUID(), "title", "Before", "description", "Synthetic"), 201).path("data");
        long version = created.path("version").asLong();
        Set<Integer> connections = barrier();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            var a = workers.submit(() -> http(owner, "PATCH", web(), Map.of("version", version, "title", "Winner A")));
            var b = workers.submit(() -> http(owner, "PATCH", web(), Map.of("version", version, "title", "Winner B")));
            var ra = a.get(30, TimeUnit.SECONDS);
            var rb = b.get(30, TimeUnit.SECONDS);
            assertThat(List.of(ra.status(), rb.status())).containsExactlyInAnyOrder(200, 409);
            assertThat(connections).hasSize(2);
            var row = websites.findByClanId(clan.getId()).orElseThrow();
            assertThat(row.getVersion()).isEqualTo(version + 1);
            assertThat(row.getTitle()).isEqualTo((ra.status() == 200 ? ra : rb).body().at("/data/title").asText());
        } finally {
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void concurrentCreateCannotBypassDatabaseOneWebsitePerClan() throws Exception {
        Set<Integer> connections = barrier();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            var a = workers.submit(() -> http(owner, "POST", web(), Map.of("slug", "race-a-" + UUID.randomUUID(), "title", "Synthetic", "description", "Synthetic")));
            var b = workers.submit(() -> http(owner, "POST", web(), Map.of("slug", "race-b-" + UUID.randomUUID(), "title", "Synthetic", "description", "Synthetic")));
            assertThat(List.of(a.get(30, TimeUnit.SECONDS).status(), b.get(30, TimeUnit.SECONDS).status())).containsExactlyInAnyOrder(201, 409);
            assertThat(connections).hasSize(2);
            assertThat(jdbc.queryForObject("select count(*) from clan_websites where clan_id=?", Long.class, clan.getId())).isEqualTo(1);
        } finally {
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }
}
