package com.company.project.module.donation;

import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.repository.DonationBankTransactionRepository;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.donation.support.DonationConfigurationLocks;
import com.fasterxml.jackson.databind.JsonNode;
import org.hibernate.Session;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.sql.Timestamp;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

@Tag("postgres-concurrency")
class DonationFinancialConcurrencyTest extends DonationFinancialFixture {
    @SpyBean private DonationFinancialAccess access;
    @SpyBean private DonationConfigurationLocks locks;
    @SpyBean private DonationBankTransactionRepository registry;
    private CyclicBarrier barrier;
    private final Set<Integer> connections = ConcurrentHashMap.newKeySet();

    @Test
    void twoReviewsWithSameVersionHaveOneWinnerAndOneJournal() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        gate(DonationFinancialAction.REVIEW);
        var body = command(d).put("decision", "REJECT_CLAIM");
        var results = race(() -> finance(owner, "POST", dp(d) + "/reviews", body, UUID.randomUUID().toString()),
                () -> finance(owner, "POST", dp(d) + "/reviews", body, UUID.randomUUID().toString()));
        winner(results);
        assertThat(saved(d).getVersion()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from donation_financial_entries where donation_id=?", Long.class, d.path("id").asLong())).isEqualTo(2);
    }

    @Test
    void approvalsCannotReserveBeyondConfirmedFunds() throws Exception {
        JsonNode d = received(100);
        JsonNode first = refundRequest(d, 60);
        JsonNode second = refundRequest(first.path("donation"), 60);
        JsonNode current = second.path("donation");
        Long one = first.at("/entry/refundRequestId").asLong();
        Long two = second.at("/entry/refundRequestId").asLong();
        gate(DonationFinancialAction.APPROVE_REFUND);
        var body = command(current).put("expectedRequestVersion", 0).put("decision", "APPROVE").put("amount", 60);
        var results = race(() -> finance(owner, "POST", dp(d) + "/refund-requests/" + one + "/review", body, UUID.randomUUID().toString()),
                () -> finance(owner, "POST", dp(d) + "/refund-requests/" + two + "/review", body, UUID.randomUUID().toString()));
        winner(results);
        assertThat(saved(d).getReservedRefundAmount()).isEqualByComparingTo("60");
        assertThat(jdbc.queryForObject("select sum(approved_amount-completed_amount-released_amount) from donation_refund_requests where donation_id=?",
                BigDecimal.class, d.path("id").asLong())).isEqualByComparingTo("60");
    }

    @Test
    void duplicateBankReferenceAcrossIndependentDonationLocksRollsBackWholeLoser() throws Exception {
        JsonNode c = campaign();
        JsonNode a = pending(reader, c, 100);
        JsonNode b = pending(reader, c, 100);
        JsonNode pa = proof(a, "REVIEW", null);
        JsonNode pb = proof(b, "REVIEW", null);
        String reference = "000" + UUID.randomUUID();
        barrier = new CyclicBarrier(2);
        doAnswer(call -> {
            Object result = delegate(call);
            meet();
            return result;
        }).when(registry).existsByAccountIdentityIdAndDirectionAndReferenceNamespaceAndReferenceScopeAndReferenceValue(
                anyLong(), anyString(), anyString(), anyString(), eq(reference));
        var results = race(() -> finance(owner, "POST", dp(a) + "/reviews",
                        bankBody(a, 100, pa, reference).put("decision", "CONFIRM_RECEIPT"), UUID.randomUUID().toString()),
                () -> finance(owner, "POST", dp(b) + "/reviews",
                        bankBody(b, 100, pb, reference).put("decision", "CONFIRM_RECEIPT"), UUID.randomUUID().toString()));
        winner(results);
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where reference_value=?", Long.class, reference)).isEqualTo(1);
        assertThat(saved(a).getConfirmedAmount().add(saved(b).getConfirmedAmount())).isEqualByComparingTo("100");
        assertThat(saved(a).getVersion() + saved(b).getVersion()).isEqualTo(1);
    }

    @Test
    void concurrentIdenticalCreateKeyCommitsOnlyOneDonationAndReplaysSafely() throws Exception {
        JsonNode c = campaign();
        String key = UUID.randomUUID().toString();
        String path = campaignsPath() + "/" + c.path("id").asLong() + "/donations";
        var body = claim(c, 100);
        barrier = new CyclicBarrier(2);
        doAnswer(call -> {
            meet();
            return delegate(call);
        }).when(locks).campaign(anyLong(), anyLong(), anyLong(), nullable(Long.class), nullable(Long.class));
        var results = race(() -> finance(reader, "POST", path, body, key), () -> finance(reader, "POST", path, body, key));
        assertThat(results.stream().map(FinanceResult::status).toList()).containsExactly(201, 201);
        assertThat(results.get(0).body().at("/data/donation/id")).isEqualTo(results.get(1).body().at("/data/donation/id"));
        assertThat(jdbc.queryForObject("select count(*) from donations where campaign_id=?", Long.class, c.path("id").asLong())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from donation_commands where idempotency_key=?", Long.class, key)).isEqualTo(1);
    }

    @Test
    void expiredClaimResponseCannotOverwriteNewVerifiedProof() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode ticket = api(reader, "POST", dp(d) + "/receipt-uploads", Map.of("expectedVersion", 0, "mime", "image/png", "sizeBytes", 100), 201);
        Long id = ticket.path("ticketId").asLong();
        String path = dp(d) + "/receipt-uploads/" + id + "/finalize";
        var firstEntered = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        var calls = new AtomicInteger();
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            if (calls.incrementAndGet() == 1) {
                firstEntered.countDown();
                assertThat(releaseFirst.await(15, TimeUnit.SECONDS)).isTrue();
            }
            return call.getArgument(1);
        }).when(proofStore).seal(anyString(), anyString(), anyString(), anyLong());
        var executor = Executors.newSingleThreadExecutor();
        try {
            var old = executor.submit(() -> finance(reader, "POST", path, Map.of("expectedVersion", 0), null));
            assertThat(firstEntered.await(15, TimeUnit.SECONDS)).isTrue();
            jdbc.update("update donation_proof_uploads set lease_until=?, version=version+1 where id=?",
                    Timestamp.from(Instant.now().minusSeconds(1)), id);
            JsonNode winner = api(reader, "POST", path, Map.of("expectedVersion", 0), 200);
            releaseFirst.countDown();
            assertThat(old.get(15, TimeUnit.SECONDS).status()).isEqualTo(409);
            assertThat(jdbc.queryForObject("select proof_id from donation_proof_uploads where id=?", Long.class, id)).isEqualTo(winner.path("id").asLong());
            assertThat(jdbc.queryForObject("select count(*) from donation_proofs where donation_id=?", Long.class, d.path("id").asLong())).isEqualTo(1);
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private void gate(DonationFinancialAction action) {
        barrier = new CyclicBarrier(2);
        doAnswer(call -> {
            meet();
            return delegate(call);
        }).when(access).lock(anyLong(), any(), eq(action));
    }

    private Object delegate(InvocationOnMock call) throws Throwable {
        return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
    }

    private void meet() throws Exception {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
        connections.add(em.unwrap(Session.class).doReturningWork(connection ->
                System.identityHashCode(connection.getMetaData().getConnection())));
        barrier.await(15, TimeUnit.SECONDS);
    }

    private List<FinanceResult> race(Checked a, Checked b) throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(a::run);
            var second = executor.submit(b::run);
            var results = List.of(first.get(25, TimeUnit.SECONDS), second.get(25, TimeUnit.SECONDS));
            assertThat(connections).hasSize(2);
            return results;
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private void winner(List<FinanceResult> results) {
        assertThat(results.stream().map(FinanceResult::status).toList()).containsExactlyInAnyOrder(200, 409);
    }

    @FunctionalInterface
    private interface Checked {
        FinanceResult run() throws Exception;
    }
}
