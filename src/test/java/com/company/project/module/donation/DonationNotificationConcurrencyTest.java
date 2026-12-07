package com.company.project.module.donation;

import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.repository.DonationNoticeRepository;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationFinancialAccess;
import org.hibernate.Session;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.List;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@Tag("postgres-concurrency")
class DonationNotificationConcurrencyTest extends DonationFinancialFixture {
    @SpyBean private DonationAuthorization authorization;
    @SpyBean private DonationFinancialAccess access;
    @SpyBean private DonationNoticeRepository notices;
    private final Set<Integer> connections = ConcurrentHashMap.newKeySet();
    private CyclicBarrier barrier;

    @Test
    void concurrentIdenticalClaimCreatesOneNoticeAndOneDelivery() throws Exception {
        var c = campaign();
        var body = claim(c, 100);
        String key = UUID.randomUUID().toString();
        String path = campaignsPath() + "/" + c.path("id").asLong() + "/donations";
        barrier = new CyclicBarrier(2);
        // The service now takes an exclusive clan lock inside reader(), before
        // campaign(). Synchronize both requests before that lock, not after it:
        // otherwise the first holds the clan lock while waiting for the second.
        doAnswer(call -> { meet(); return delegate(call); }).when(authorization)
                .reader(any(), eq(clan.getId()));
        var results = race(() -> finance(reader, "POST", path, body, key).status(),
                () -> finance(reader, "POST", path, body, key).status());
        assertThat(results).containsExactly(201, 201);
        assertThat(jdbc.queryForObject("select count(*) from donation_notices n join donations d on n.donation_id=d.id where d.campaign_id=?",
                Long.class, c.path("id").asLong())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from notification_deliveries nd join donation_notices n on nd.notification_id=n.notification_id "
                + "join donations d on n.donation_id=d.id where d.campaign_id=?", Long.class, c.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void competingReviewsNotifyOnlyForTheCommittedWinner() throws Exception {
        var d = pending(reader, campaign(), 100);
        var body = command(d).put("decision", "REJECT_CLAIM");
        barrier = new CyclicBarrier(2);
        doAnswer(call -> { meet(); return delegate(call); }).when(access).lock(anyLong(), any(), eq(DonationFinancialAction.REVIEW));
        var results = race(() -> finance(owner, "POST", dp(d) + "/reviews", body, UUID.randomUUID().toString()).status(),
                () -> finance(owner, "POST", dp(d) + "/reviews", body, UUID.randomUUID().toString()).status());
        assertThat(results).containsExactlyInAnyOrder(200, 409);
        assertThat(saved(d).getVersion()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from donation_notices where donation_id=? and kind='REJECT_CLAIM'",
                Long.class, d.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void twoReadRequestsAreIdempotentAndDoNotChangeMoney() throws Exception {
        var d = received(100);
        Long id = jdbc.queryForObject("select notification_id from donation_notices where donation_id=? and recipient_id=?",
                Long.class, d.path("id").asLong(), reader.getId());
        barrier = new CyclicBarrier(2);
        doAnswer(call -> { meet(); return delegate(call); }).when(notices).visibleClan(eq(reader.getId()), eq(id));
        String path = "/api/v1/donations/notifications/" + id + "/read";
        var results = race(() -> mvc.perform(post(path).header("Authorization", bearer(reader))).andReturn().getResponse().getStatus(),
                () -> mvc.perform(post(path).header("Authorization", bearer(reader))).andReturn().getResponse().getStatus());
        assertThat(results).containsExactly(204, 204);
        assertThat(jdbc.queryForObject("select status from notifications where id=?", String.class, id)).isEqualTo("READ");
        assertThat(saved(d).getVersion()).isEqualTo(d.path("version").asLong());
        assertThat(saved(d).getConfirmedAmount()).isEqualByComparingTo("100");
    }

    private Object delegate(InvocationOnMock call) throws Throwable {
        return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
    }

    private void meet() throws Exception {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
        connections.add(em.unwrap(Session.class).doReturningWork(c -> System.identityHashCode(c.getMetaData().getConnection())));
        barrier.await(15, TimeUnit.SECONDS);
    }

    private List<Integer> race(Checked a, Checked b) throws Exception {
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
        int run() throws Exception;
    }
}
