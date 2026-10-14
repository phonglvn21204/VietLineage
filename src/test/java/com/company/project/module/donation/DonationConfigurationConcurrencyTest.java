package com.company.project.module.donation;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import com.company.project.module.donation.repository.FundAccountIdentityRepository;
import com.company.project.module.donation.repository.FundAccountRepository;
import com.company.project.module.donation.repository.FundAccountVersionRepository;
import com.company.project.module.donation.support.DonationConfigurationLocks;
import com.company.project.module.event.EventIntegrationFixture;
import com.fasterxml.jackson.databind.JsonNode;
import org.hibernate.Session;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

@Tag("postgres-concurrency")
class DonationConfigurationConcurrencyTest extends EventIntegrationFixture {
    @SpyBean private DonationConfigurationLocks locks;
    @SpyBean private FundAccountIdentityRepository identities;
    @Autowired private FundAccountRepository accounts;
    @Autowired private FundAccountVersionRepository snapshots;
    @Autowired private DonationCampaignRepository campaigns;
    private CyclicBarrier barrier;
    private final Set<Integer> connections = ConcurrentHashMap.newKeySet();

    private String funds(Long clanId) {
        return "/api/v1/clans/" + clanId + "/fund-accounts";
    }

    private String campaignBase() {
        return "/api/v1/clans/" + clan.getId() + "/donation-campaigns";
    }

    private JsonNode account() throws Exception {
        return send(owner, "POST", funds(clan.getId()), Map.of("bankSource", "SYNTHETIC-RACE",
                "accountNumber", "000" + UUID.randomUUID(), "holderName", "Synthetic holder", "enabled", true), 201).path("data");
    }

    private JsonNode campaign() throws Exception {
        JsonNode a = account();
        return send(owner, "POST", campaignBase(), Map.of("name", "Synthetic race", "purpose", "Synthetic purpose",
                "cancellationRules", "Synthetic rules", "supportContact", "Synthetic contact",
                "opensAt", "2026-01-01T00:00:00", "fundAccountId", a.path("id").longValue(),
                "expectedFundAccountVersion", 0), 201).path("data");
    }

    @Test
    void twoAccountPatchesAppendOnlyOneSnapshotAndConsumeOneVersion() throws Exception {
        JsonNode a = account();
        String path = funds(clan.getId()) + "/" + a.path("id").longValue();
        barrier = new CyclicBarrier(2);
        doAnswer(this::beforeLock).when(locks).account(anyLong(), anyLong());
        List<HttpResult> results = race(() -> http(owner, "PATCH", path, Map.of("expectedVersion", 0, "holderName", "First")),
                () -> http(owner, "PATCH", path, Map.of("expectedVersion", 0, "holderName", "Second")));
        oneWinner(results);
        assertThat(accounts.findById(a.path("id").longValue()).orElseThrow().getVersion()).isEqualTo(1);
        tx(() -> assertThat(em.createQuery("select count(s) from FundAccountVersion s where s.fundAccount.id = :id", Long.class)
                .setParameter("id", a.path("id").longValue()).getSingleResult()).isEqualTo(2));
        String winner = results.stream().filter(r -> r.status() == 200).findFirst().orElseThrow().body().at("/data/holderName").textValue();
        assertThat(snapshots.findFirstByFundAccountIdOrderByConfigVersionDesc(a.path("id").longValue()).orElseThrow().getHolderName()).isEqualTo(winner);
    }

    @Test
    void twoCampaignPatchesKeepExactlyTheWinningUpdate() throws Exception {
        JsonNode c = campaign();
        String path = campaignBase() + "/" + c.path("id").longValue();
        campaignGate();
        List<HttpResult> results = race(() -> http(owner, "PATCH", path, Map.of("expectedVersion", 0, "name", "First")),
                () -> http(owner, "PATCH", path, Map.of("expectedVersion", 0, "name", "Second")));
        oneWinner(results);
        var saved = campaigns.findById(c.path("id").longValue()).orElseThrow();
        assertThat(saved.getVersion()).isEqualTo(1);
        assertThat(saved.getName()).isEqualTo(results.stream().filter(r -> r.status() == 200).findFirst().orElseThrow().body().at("/data/name").textValue());
    }

    @Test
    void openAndCancelCannotBothApplyAtTheSameVersion() throws Exception {
        JsonNode c = campaign();
        String path = campaignBase() + "/" + c.path("id").longValue();
        campaignGate();
        List<HttpResult> results = race(() -> http(owner, "POST", path + "/open", Map.of("expectedVersion", 0)),
                () -> http(owner, "POST", path + "/cancel", Map.of("expectedVersion", 0, "reason", "Synthetic cancellation")));
        oneWinner(results);
        var saved = campaigns.findById(c.path("id").longValue()).orElseThrow();
        assertThat(saved.getVersion()).isEqualTo(1);
        assertThat(saved.getStatus().name()).isEqualTo(results.stream().filter(r -> r.status() == 200).findFirst().orElseThrow().body().at("/data/status").textValue());
    }

    @Test
    void simultaneousNewIdentityAcrossClansRollsBackLoserWithNamedUniqueConflict() throws Exception {
        Clan other = newClan(owner);
        String number = "000" + UUID.randomUUID();
        Map<String, Object> body = Map.of("bankSource", "SYNTHETIC-RACE", "accountNumber", number, "holderName", "Synthetic holder");
        barrier = new CyclicBarrier(2);
        doAnswer(invocation -> {
            Object result = delegate(invocation);
            meet();
            return result;
        }).when(identities).findByBankSourceAndAccountNumber(anyString(), anyString());
        List<HttpResult> results = race(() -> http(owner, "POST", funds(clan.getId()), body),
                () -> http(owner, "POST", funds(other.getId()), body));
        assertThat(results.stream().map(HttpResult::status).toList()).containsExactlyInAnyOrder(201, 409);
        tx(() -> {
            assertThat(em.createQuery("select count(i) from FundAccountIdentity i where i.bankSource = :bank and i.accountNumber = :number", Long.class)
                    .setParameter("bank", "SYNTHETIC-RACE").setParameter("number", number).getSingleResult()).isEqualTo(1);
            assertThat(em.createQuery("select count(a) from FundAccount a where a.clan.id in :ids", Long.class)
                    .setParameter("ids", List.of(clan.getId(), other.getId())).getSingleResult()).isEqualTo(1);
        });
    }

    private void campaignGate() {
        barrier = new CyclicBarrier(2);
        doAnswer(this::beforeLock).when(locks).campaign(anyLong(), anyLong(), anyLong(), nullable(Long.class), nullable(Long.class));
        doAnswer(this::beforeLock).when(locks).stopCampaign(anyLong(), anyLong(), anyLong());
    }

    private Object beforeLock(InvocationOnMock invocation) throws Throwable {
        meet();
        return delegate(invocation);
    }

    private Object delegate(InvocationOnMock invocation) throws Throwable {
        return mockingDetails(invocation.getMock()).getMockCreationSettings().getDefaultAnswer().answer(invocation);
    }

    private void meet() throws Exception {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
        connections.add(em.unwrap(Session.class).doReturningWork(connection ->
                System.identityHashCode(connection.getMetaData().getConnection())));
        barrier.await(15, TimeUnit.SECONDS);
    }

    private List<HttpResult> race(Checked first, Checked second) throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        try {
            var a = executor.submit(first::run);
            var b = executor.submit(second::run);
            List<HttpResult> results = List.of(a.get(25, TimeUnit.SECONDS), b.get(25, TimeUnit.SECONDS));
            assertThat(connections).hasSize(2);
            return results;
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private void oneWinner(List<HttpResult> results) {
        assertThat(results.stream().map(HttpResult::status).toList()).containsExactlyInAnyOrder(200, 409);
        assertThat(results.stream().filter(r -> r.status() == 409).findFirst().orElseThrow().body().path("errorCode").textValue())
                .isEqualTo("DONATION_VERSION_CONFLICT");
    }

    @FunctionalInterface
    private interface Checked {
        HttpResult run() throws Exception;
    }
}
