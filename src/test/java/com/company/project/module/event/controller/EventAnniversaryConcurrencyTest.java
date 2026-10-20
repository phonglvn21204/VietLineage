package com.company.project.module.event.controller;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.familytree.entity.GenealogyDate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("postgres-concurrency")
class EventAnniversaryConcurrencyTest extends EventIntegrationFixture {
    @Test
    void twoIndependentHttpTransactionsGenerateOneCommittedOccurrence() throws Exception {
        tx(() -> {
            GenealogyDate date = GenealogyDate.exact(LocalDate.of(2024, 2, 10));
            date.setYear(null);
            members.findById(member.getId()).orElseThrow().setDeathAnniversary(date);
        });
        String url = "/api/v1/clans/" + clan.getId() + "/members/" + member.getId() + "/anniversaries";
        var preview = send(owner, "GET", url + "?year=2026", null, 200).path("data");
        var body = Map.of("year", 2026, "time", "09:00:00", "name", "Synthetic anniversary",
                "expectedTreeVersion", preview.path("treeVersion").longValue(),
                "expectedMemberVersion", preview.path("memberVersion").longValue());
        var barrier = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return http(owner, "POST", url, body);
            });
            var second = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return http(owner, "POST", url, body);
            });
            var a = first.get(30, TimeUnit.SECONDS);
            var b = second.get(30, TimeUnit.SECONDS);
            assertThat(a.status()).isEqualTo(200);
            assertThat(b.status()).isEqualTo(200);
            assertThat(a.body().at("/data/0/id")).isEqualTo(b.body().at("/data/0/id"));
            assertThat(events.findByRelatedMemberIdAndOccurrenceYear(member.getId(), 2026)).hasSize(1);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }
}
