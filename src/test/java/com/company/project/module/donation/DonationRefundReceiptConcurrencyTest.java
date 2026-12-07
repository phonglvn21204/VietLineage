package com.company.project.module.donation;

import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.fasterxml.jackson.databind.JsonNode;
import org.hibernate.Session;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

@Tag("postgres-concurrency")
class DonationRefundReceiptConcurrencyTest extends DonationFinancialFixture {
    @SpyBean private DonationFinancialAccess access;
    private CyclicBarrier barrier;
    private final Set<Integer> connections = ConcurrentHashMap.newKeySet();

    private record Transfer(JsonNode donation, long transferId) {
    }

    private Transfer transfer(int amount) throws Exception {
        JsonNode d = received(amount);
        JsonNode r = refundRequest(d, amount);
        d = r.path("donation");
        long requestId = r.at("/entry/refundRequestId").asLong();
        d = approve(d, requestId, amount).path("donation");
        JsonNode p = proof(d, "REFUND_TRANSFER", requestId);
        JsonNode result = api(owner, "POST", dp(d) + "/refund-requests/" + requestId + "/transfers",
                bankBody(d, amount, p, UUID.randomUUID().toString()).put("expectedRequestVersion", 1), 200);
        return new Transfer(result.path("donation"), result.at("/entry/id").asLong());
    }

    private String receipt(JsonNode d, long transfer) {
        return dp(d) + "/refund-transfers/" + transfer + "/receipt";
    }

    @Test
    void twoAcknowledgementsWithSameVersionHaveOneWinner() throws Exception {
        Transfer t = transfer(80);
        String path = receipt(t.donation(), t.transferId());
        gate();
        var body = Map.of("expectedVersion", 0L, "state", "RECEIVED");
        var results = race(
                () -> finance(reader, "POST", path, body, UUID.randomUUID().toString()),
                () -> finance(reader, "POST", path, body, UUID.randomUUID().toString()));
        assertThat(results.stream().map(FinanceResult::status).toList()).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject(
                "select count(*) from donation_refund_receipt_events where transfer_entry_id=?",
                Long.class, t.transferId())).isEqualTo(1);
    }

    @Test
    void concurrentReplayWithSameKeyCreatesOneStatement() throws Exception {
        Transfer t = transfer(80);
        String path = receipt(t.donation(), t.transferId());
        gate();
        String key = UUID.randomUUID().toString();
        var body = Map.of("expectedVersion", 0L, "state", "RECEIVED");
        var results = race(
                () -> finance(reader, "POST", path, body, key),
                () -> finance(reader, "POST", path, body, key));
        assertThat(results.stream().map(FinanceResult::status).toList()).containsExactlyInAnyOrder(200, 200);
        assertThat(jdbc.queryForObject(
                "select count(*) from donation_refund_receipt_events where transfer_entry_id=?",
                Long.class, t.transferId())).isEqualTo(1);
    }

    private void gate() {
        barrier = new CyclicBarrier(2);
        doAnswer(call -> {
            meet();
            return delegate(call);
        }).when(access).lock(anyLong(), any(), eq(DonationFinancialAction.REQUEST_REFUND));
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

    @FunctionalInterface
    private interface Checked {
        FinanceResult run() throws Exception;
    }
}
