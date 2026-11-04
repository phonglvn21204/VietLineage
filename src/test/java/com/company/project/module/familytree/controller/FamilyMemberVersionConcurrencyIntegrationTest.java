package com.company.project.module.familytree.controller;

import com.company.project.module.familytree.FamilyMemberVersionTestFixture;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

@Tag("postgres-concurrency")
class FamilyMemberVersionConcurrencyIntegrationTest extends FamilyMemberVersionTestFixture {
    @SpyBean private FamilyTreeRepository treeLocks;
    private final AtomicReference<CyclicBarrier> lockBoundary = new AtomicReference<>();
    private final Set<Integer> backendIds = ConcurrentHashMap.newKeySet();

    @BeforeEach
    void observeIndependentTransactionsBeforeTreeLock() {
        backendIds.clear();
        doAnswer(invocation -> {
            CyclicBarrier barrier = lockBoundary.get();
            if (barrier != null && tree.getId().equals(invocation.getArgument(0))) {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                backendIds.add(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                barrier.await(20, TimeUnit.SECONDS);
            }
            // Spring Data proxies delegate repository calls instead of implementing concrete methods.
            return mockingDetails(invocation.getMock()).getMockCreationSettings()
                    .getDefaultAnswer().answer(invocation);
        }).when(treeLocks).lockClanByTreeId(anyLong());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void twoPatchesConsumeExactlyOneVersionOnIndependentPostgresConnections(boolean changeProfile)
            throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        lockBoundary.set(new CyclicBarrier(2));
        try {
            var first = pool.submit(() -> frozenPatch("Alpha", changeProfile));
            var second = pool.submit(() -> frozenPatch("Beta", changeProfile));
            HttpResult a = first.get(40, TimeUnit.SECONDS);
            HttpResult b = second.get(40, TimeUnit.SECONDS);
            assertThat(List.of(a.status(), b.status())).containsExactlyInAnyOrder(200, 409);
            HttpResult winner = a.status() == 200 ? a : b;
            HttpResult loser = a.status() == 409 ? a : b;
            assertThat(winner.body().at("/data/version").longValue()).isEqualTo(1);
            assertThat(loser.body().path("errorCode").textValue()).isEqualTo("VERSION_CONFLICT");
            assertThat(loser.body().has("data")).isFalse();
            String alias = winner.body().at("/data/names/0/value").textValue();
            committed(1, List.of(alias));
            assertThat(members.findById(member.getId()).orElseThrow().getFullName())
                    .isEqualTo(changeProfile ? "Synthetic " + alias : "Synthetic profile");
            auditVersions(1);
            assertThat(backendIds).hasSize(2);
        } finally {
            lockBoundary.set(null);
            pool.shutdownNow();
            assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        }
    }

    private HttpResult frozenPatch(String alias, boolean changeProfile) throws Exception {
        try (var ignored = fixedClock()) {
            String name = changeProfile ? ",\"fullName\":\"Synthetic " + alias + "\"" : "";
            return patchProfile("{\"expectedVersion\":0,\"names\":[{\"value\":\"" + alias + "\"}]" + name + "}");
        }
    }
}
