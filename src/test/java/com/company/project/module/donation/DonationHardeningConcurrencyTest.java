package com.company.project.module.donation;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.hibernate.Session;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.boot.test.mock.mockito.SpyBean;

import java.math.BigDecimal;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

@Tag("postgres-concurrency")
class DonationHardeningConcurrencyTest extends DonationFinancialFixture {
    @SpyBean private DonationAuthorization auth;
    @SpyBean private DonationFinancialAccess access;
    private final Set<Integer> connections = ConcurrentHashMap.newKeySet();

    @Test
    void transferAndReleaseCannotBothSpendTheSameReservation() throws Exception {
        JsonNode d = received(100);
        JsonNode request = refundRequest(d, 100);
        long rid = request.at("/entry/refundRequestId").asLong();
        d = approve(request.path("donation"), rid, 100).path("donation");
        JsonNode p = proof(d, "REFUND_TRANSFER", rid);
        var transfer = bankBody(d, 60, p, UUID.randomUUID().toString()).put("expectedRequestVersion", 1);
        var release = command(d).put("expectedRequestVersion", 1).put("noOutstandingTransfer", true);
        String path = dp(d) + "/refund-requests/" + rid;
        gate();
        winner(race(() -> finance(owner, "POST", path + "/transfers", transfer, UUID.randomUUID().toString()),
                () -> finance(owner, "POST", path + "/release", release, UUID.randomUUID().toString())));
        JsonNode finalD = current(d);
        assertThat(finalD.path("version").asLong()).isEqualTo(d.path("version").asLong() + 1);
        assertThat(finalD.path("refundedAmount").asInt()).isIn(0, 60);
        assertThat(finalD.path("reservedRefundAmount").asInt()).isEqualTo(finalD.path("refundedAmount").asInt() == 60 ? 40 : 0);
        assertThat(jdbc.queryForObject("select completed_amount+released_amount from donation_refund_requests where id=?",
                BigDecimal.class, rid).add(new BigDecimal(finalD.path("reservedRefundAmount").asText()))).isEqualByComparingTo("100");
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=? and direction='OUT'", Long.class,
                d.path("id").asLong())).isEqualTo(finalD.path("refundedAmount").asInt() == 60 ? 1 : 0);
    }

    @Test
    void twoTransfersCannotDoubleRecordOrExceedReservation() throws Exception {
        JsonNode d = received(100);
        JsonNode request = refundRequest(d, 100);
        long rid = request.at("/entry/refundRequestId").asLong();
        d = approve(request.path("donation"), rid, 100).path("donation");
        JsonNode a = proof(d, "REFUND_TRANSFER", rid);
        JsonNode b = proof(d, "REFUND_TRANSFER", rid);
        var one = bankBody(d, 60, a, UUID.randomUUID().toString()).put("expectedRequestVersion", 1);
        var two = bankBody(d, 60, b, UUID.randomUUID().toString()).put("expectedRequestVersion", 1);
        String path = dp(d) + "/refund-requests/" + rid + "/transfers";
        gate();
        winner(race(() -> finance(owner, "POST", path, one, UUID.randomUUID().toString()),
                () -> finance(owner, "POST", path, two, UUID.randomUUID().toString())));
        assertThat(saved(d).getRefundedAmount()).isEqualByComparingTo("60");
        assertThat(saved(d).getReservedRefundAmount()).isEqualByComparingTo("40");
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=? and direction='OUT'", Long.class,
                d.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void adjustmentAndApprovalCannotInvalidateConfirmedMoneyOrFreshConsent() throws Exception {
        JsonNode d = received(100);
        JsonNode request = refundRequest(d, 80);
        d = request.path("donation");
        JsonNode p = proof(d, "ADJUSTMENT", null);
        String reference = jdbc.queryForObject("select reference_value from donation_bank_transactions where donation_id=?", String.class, d.path("id").asLong());
        JsonNode consent = api(reader, "POST", dp(d) + "/amount-consents", command(d).put("amount", 50)
                .put("bankReference", reference).put("bankOccurredAt", "2026-01-01T12:00:00"), 200);
        d = consent.path("donation");
        var adjustment = command(d).put("correctedAmount", 50).put("proofId", p.path("id").asLong())
                .put("mismatchConsentId", consent.at("/entry/id").asLong());
        var approval = command(d).put("expectedRequestVersion", 0).put("decision", "APPROVE").put("amount", 80);
        String path = dp(d);
        gate();
        winner(race(() -> finance(owner, "POST", path + "/adjustments", adjustment, UUID.randomUUID().toString()),
                () -> finance(owner, "POST", path + "/refund-requests/" + request.at("/entry/refundRequestId").asLong() + "/review", approval, UUID.randomUUID().toString())));
        var state = saved(d);
        assertThat(state.getConfirmedAmount()).isGreaterThanOrEqualTo(state.getReservedRefundAmount());
        assertThat(state.getVersion()).isEqualTo(d.path("version").asLong() + 1);
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=?", Long.class, d.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void twoAllocationsCannotOverallocateOrCreateBankIncome() throws Exception {
        JsonNode account = account();
        JsonNode source = campaign(account, null);
        JsonNode targetA = campaign(account, null);
        JsonNode targetB = campaign(account, null);
        JsonNode d = confirm(pending(reader, source, 100), 100, UUID.randomUUID().toString()).path("donation");
        JsonNode cancelled = api(owner, "POST", campaignsPath() + "/" + source.path("id").asLong() + "/cancel",
                Map.of("expectedVersion", 1, "reason", "Synthetic stop"), 200);
        var body = command(d).put("choice", "CHANGE_PURPOSE").put("amount", 60)
                .put("expectedCampaignVersion", cancelled.path("version").asLong()).put("expectedTargetCampaignVersion", 1);
        var a = body.deepCopy().put("targetCampaignId", targetA.path("id").asLong());
        var b = body.deepCopy().put("targetCampaignId", targetB.path("id").asLong());
        String path = dp(d) + "/disposition-consents";
        gate();
        winner(race(() -> finance(reader, "POST", path, a, UUID.randomUUID().toString()),
                () -> finance(reader, "POST", path, b, UUID.randomUUID().toString())));
        assertThat(saved(d).getAllocatedAmount()).isEqualByComparingTo("60");
        assertThat(jdbc.queryForObject("select sum(amount) from donation_financial_entries where donation_id=? and kind='DISPOSITION'", BigDecimal.class,
                d.path("id").asLong())).isEqualByComparingTo("60");
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=?", Long.class, d.path("id").asLong())).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"close", "cancel", "disable"})
    void intakeAndStopHaveOnlyValidCommitOrderedOutcomes(String stop) throws Exception {
        JsonNode account = account();
        JsonNode c = campaign(account, null);
        String path = campaignsPath() + "/" + c.path("id").asLong();
        String stopPath = "disable".equals(stop) ? "/api/v1/clans/" + clan.getId() + "/fund-accounts/" + account.path("id").asLong()
                : path + "/" + stop;
        Object body = "disable".equals(stop) ? Map.of("expectedVersion", 0, "enabled", false)
                : "cancel".equals(stop) ? Map.of("expectedVersion", 1, "reason", "Synthetic stop") : Map.of("expectedVersion", 1);
        gate();
        var results = race(() -> finance(reader, "POST", path + "/donations", claim(c, 100), UUID.randomUUID().toString()),
                () -> finance(owner, "disable".equals(stop) ? "PATCH" : "POST", stopPath, body, UUID.randomUUID().toString()));
        assertThat(results.get(1).status()).isEqualTo(200);
        assertThat(results.get(0).status()).isIn(201, 409);
        assertThat(jdbc.queryForObject("select count(*) from donations where campaign_id=?", Long.class, c.path("id").asLong()))
                .isEqualTo(results.get(0).status() == 201 ? 1 : 0);
    }

    @Test
    void ownerRevokedBeforeScopeLockCannotUseCachedClanAuthority() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        User replacement = newUser();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        doAnswer(call -> {
            if (calls.incrementAndGet() == 1) {
                em.find(Clan.class, clan.getId());
                entered.countDown();
                assertThat(resume.await(15, TimeUnit.SECONDS)).isTrue();
            }
            return delegate(call);
        }).when(auth).scope(eq(clan.getId()));
        var executor = Executors.newSingleThreadExecutor();
        try {
            var review = executor.submit(() -> finance(owner, "POST", dp(d) + "/reviews", command(d).put("decision", "REJECT_CLAIM"), UUID.randomUUID().toString()));
            assertThat(entered.await(15, TimeUnit.SECONDS)).isTrue();
            tx(() -> em.find(Clan.class, clan.getId()).setOwner(replacement));
            resume.countDown();
            assertThat(review.get(20, TimeUnit.SECONDS).status()).isEqualTo(403);
            assertThat(saved(d).getVersion()).isZero();
        } finally {
            resume.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"owner", "user", "membership"})
    void authorityRevocationAfterLockWaitsForFinancialCommit(String kind) throws Exception {
        JsonNode c = campaign();
        JsonNode d = pending(reader, c, 100);
        User replacement = newUser();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        CountDownLatch writerEntered = new CountDownLatch(1);
        AtomicInteger writerPid = new AtomicInteger();
        DonationFinancialAction action = "membership".equals(kind) ? DonationFinancialAction.CREATE_DONATION : DonationFinancialAction.REVIEW;
        if (action == DonationFinancialAction.REVIEW) {
            doAnswer(call -> {
                Object result = delegate(call);
                entered.countDown();
                assertThat(resume.await(15, TimeUnit.SECONDS)).isTrue();
                return result;
            }).when(access).lock(anyLong(), any(), eq(action));
        } else {
            doAnswer(call -> {
                entered.countDown();
                assertThat(resume.await(15, TimeUnit.SECONDS)).isTrue();
                return null;
            }).when(bankPolicy).requireSource(any());
        }
        var executor = Executors.newFixedThreadPool(2);
        try {
            var finance = executor.submit(() -> action == DonationFinancialAction.REVIEW
                    ? finance(owner, "POST", dp(d) + "/reviews", command(d).put("decision", "REJECT_CLAIM"), UUID.randomUUID().toString())
                    : finance(reader, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/donations", claim(c, 100), UUID.randomUUID().toString()));
            assertThat(entered.await(15, TimeUnit.SECONDS)).isTrue();
            var revoke = executor.submit(() -> tx(() -> {
                writerPid.set(((Number) em.createNativeQuery("select pg_backend_pid()").getSingleResult()).intValue());
                writerEntered.countDown();
                String sql = switch (kind) {
                    case "owner" -> "update clans set owner_id=" + replacement.getId() + " where id=" + clan.getId();
                    case "user" -> "update users set status='INACTIVE' where id=" + owner.getId();
                    default -> "update clan_memberships set status='REMOVED' where clan_id=" + clan.getId() + " and user_id=" + reader.getId();
                };
                em.createNativeQuery(sql).executeUpdate();
            }));
            assertThat(writerEntered.await(15, TimeUnit.SECONDS)).isTrue();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            boolean blocked = false;
            while (System.nanoTime() < deadline && !revoke.isDone()) {
                if (Boolean.TRUE.equals(jdbc.queryForObject("select cardinality(pg_blocking_pids(?))>0", Boolean.class, writerPid.get()))) {
                    blocked = true;
                    break;
                }
            }
            assertThat(blocked).as("revocation must wait on database authority locks").isTrue();
            resume.countDown();
            assertThat(finance.get(20, TimeUnit.SECONDS).status()).isEqualTo(action == DonationFinancialAction.REVIEW ? 200 : 201);
            revoke.get(20, TimeUnit.SECONDS);
            if ("owner".equals(kind)) {
                api(owner, "GET", dp(d), null, 404);
            } else if ("user".equals(kind)) {
                api(owner, "GET", dp(d), null, 401);
            } else {
                api(reader, "GET", dp(d), null, 200);
                api(reader, "GET", campaignsPath(), null, 404);
            }
        } finally {
            resume.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private void gate() {
        CyclicBarrier barrier = new CyclicBarrier(2);
        AtomicInteger calls = new AtomicInteger();
        doAnswer(call -> {
            Object result = delegate(call);
            if (calls.incrementAndGet() <= 2) {
                connections.add(em.unwrap(Session.class).doReturningWork(connection ->
                        System.identityHashCode(connection.getMetaData().getConnection())));
                barrier.await(15, TimeUnit.SECONDS);
            }
            return result;
        }).when(auth).caller(anyLong());
    }

    private Object delegate(InvocationOnMock call) throws Throwable {
        return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
    }

    private List<FinanceResult> race(Checked a, Checked b) throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(a::run);
            var second = executor.submit(b::run);
            var result = List.of(first.get(25, TimeUnit.SECONDS), second.get(25, TimeUnit.SECONDS));
            assertThat(connections).hasSize(2);
            return result;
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
