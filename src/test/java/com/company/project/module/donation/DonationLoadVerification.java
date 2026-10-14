package com.company.project.module.donation;

import com.company.project.module.donation.entity.DonationNotice;
import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.repository.DonationNoticeRepository;
import com.company.project.module.donation.support.DonationConfigurationLocks;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

/** Explicit runner only: the name deliberately does not match default Surefire discovery. */
@Tag("donation-load")
@ExtendWith(DonationLoadVerification.Guard.class)
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Timeout(300)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DonationLoadVerification extends DonationFinancialFixture {
    @Autowired private EntityManagerFactory factory;
    @SpyBean private DonationNoticeRepository notices;
    @SpyBean private DonationConfigurationLocks locks;
    @SpyBean private DonationFinancialAccess access;

    @ParameterizedTest
    @Order(1)
    @CsvSource({"1000,10000", "5000,50000"})
    void benchmarkListsAndCancellation(int donors, int contributions) throws Exception {
        JsonNode c = campaign();
        long campaignId = c.path("id").asLong();
        seed(c, donors, contributions);
        // A small, genuine API receipt keeps summary validation non-zero without fabricating bank settlement.
        JsonNode paid = confirm(pending(reader, c, 1000), 1000, UUID.randomUUID().toString()).path("donation");
        JsonNode r = refundRequest(paid, 300);
        paid = approve(r.path("donation"), r.at("/entry/refundRequestId").asLong(), 300).path("donation");
        List<Map<String, Object>> metrics = new ArrayList<>();
        int expected = contributions + 1;
        long ownerUnread = count("select count(*) from donation_notices n join donations d on n.donation_id=d.id where d.clan_id=? and n.recipient_id=?", clan.getId(), owner.getId());
        measure(metrics, "owner-ledger-first", () -> page(owner, "/api/v1/clans/" + clan.getId() + "/donations?page=0&size=20", expected));
        measure(metrics, "owner-ledger-last", () -> page(owner, "/api/v1/clans/" + clan.getId() + "/donations?page=" + ((expected - 1) / 20) + "&size=20", expected));
        measure(metrics, "donor-history", () -> page(reader, "/api/v1/donations/me?page=0&size=20", 1));
        measure(metrics, "owner-inbox", () -> page(owner, "/api/v1/donations/notifications?page=0&size=20", ownerUnread));
        measure(metrics, "owner-unread", () -> {
            assertThat(api(owner, "GET", "/api/v1/donations/notifications/unread-count", null, 200).asLong()).isEqualTo(ownerUnread);
        });
        measure(metrics, "summary", () -> {
            JsonNode s = api(reader, "GET", campaignsPath() + "/" + campaignId + "/summary", null, 200);
            assertThat(s.path("originalReceived").asInt()).isEqualTo(1000);
            assertThat(s.path("refundReserved").asInt()).isEqualTo(300);
            assertThat(s.path("completedRefund").asInt()).isZero();
        });
        long versionSum = count("select sum(version) from donations where campaign_id=?", campaignId);
        long beforeSql = stats().getPrepareStatementCount();
        long beforeFlush = stats().getFlushCount();
        long started = System.nanoTime();
        JsonNode stopped = cancel(c, 200);
        double elapsed = millis(started);
        long statements = stats().getPrepareStatementCount() - beforeSql;
        long flushes = stats().getFlushCount() - beforeFlush;
        assertThat(stopped.path("status").asText()).isEqualTo("CANCELLED");
        assertThat(stopped.path("version").asLong()).isEqualTo(c.path("version").asLong() + 1);
        assertCancellation(campaignId, donors + 1);
        assertThat(count("select sum(version) from donations where campaign_id=?", campaignId)).isEqualTo(versionSum);
        assertThat(count("select count(*) from donations where campaign_id=?", campaignId)).isEqualTo(expected);
        metrics.add(Map.of("operation", "cancel", "samples", 1, "elapsedMs", elapsed,
                "hibernateStatements", statements, "hibernateFlushes", flushes));
        long batches = (donors + 100L) / 100L;
        assertThat(flushes).as("bounded cancellation flush count").isLessThanOrEqualTo(3 * batches + 10);
        assertThat(statements).as("no per-donor SELECT during cancellation").isLessThanOrEqualTo(3L * (donors + 1) + 3 * batches + 30);
        cancel(c, 409);
        assertCancellation(campaignId, donors + 1);
        pagination(campaignId, expected);
        api(reader, "GET", "/api/v1/clans/" + clan.getId() + "/donations", null, 403);
        User outsider = newUser();
        assertThat(api(outsider, "GET", "/api/v1/donations/me", null, 200).path("totalElements").asInt()).isZero();
        assertThat(api(outsider, "GET", "/api/v1/donations/notifications", null, 200).path("totalElements").asInt()).isZero();
        JsonNode finalSummary = api(reader, "GET", campaignsPath() + "/" + campaignId + "/summary", null, 200);
        assertThat(finalSummary.path("originalReceived").asInt()).isEqualTo(1000);
        assertThat(finalSummary.path("refundReserved").asInt()).isEqualTo(300);
        report("scale-" + donors + "-" + contributions, Map.of("donors", donors + 1,
                "contributions", expected, "readWarmups", 3, "readSamples", 20, "measurements", metrics));
    }

    @Test
    @Order(2)
    void fanoutFailureRollsBackAndRetryIsComplete() throws Exception {
        JsonNode c = campaign();
        seed(c, 1000, 10000);
        long campaignId = c.path("id").asLong();
        long notificationCount = count("select count(*) from notifications");
        long deliveryCount = count("select count(*) from notification_deliveries");
        AtomicInteger attempts = new AtomicInteger();
        doAnswer(call -> {
            DonationNotice notice = call.getArgument(0);
            if ("CAMPAIGN_CANCELLED".equals(notice.getKind()) && attempts.incrementAndGet() == 500) {
                throw new IllegalStateException("synthetic cancellation persistence failure");
            }
            return delegate(call);
        }).when(notices).save(any(DonationNotice.class));
        doAnswer(call -> {
            DonationNotice notice = call.getArgument(0);
            if ("CAMPAIGN_CANCELLED".equals(notice.getKind()) && attempts.incrementAndGet() == 500) {
                throw new IllegalStateException("synthetic cancellation persistence failure");
            }
            return delegate(call);
        }).when(notices).saveAndFlush(any(DonationNotice.class));
        cancel(c, 500);
        assertThat(attempts.get()).isEqualTo(500);
        assertThat(count("select version from donation_campaigns where id=?", campaignId)).isEqualTo(c.path("version").asLong());
        assertThat(jdbc.queryForObject("select status from donation_campaigns where id=?", String.class, campaignId)).isEqualTo("OPEN");
        assertThat(count("select count(*) from notifications")).isEqualTo(notificationCount);
        assertThat(count("select count(*) from notification_deliveries")).isEqualTo(deliveryCount);
        assertThat(cancelCount(campaignId)).isZero();
        doAnswer(this::delegate).when(notices).save(any(DonationNotice.class));
        doAnswer(this::delegate).when(notices).saveAndFlush(any(DonationNotice.class));
        cancel(c, 200);
        assertCancellation(campaignId, 1000);
        report("rollback", Map.of("failureAtDonor", 500, "donors", 1000, "retryComplete", true,
                "partialRowsAfterFailure", 0));
    }

    @Test
    @Order(3)
    void cancellationCommitSerializesNewIntakeUnderFanout() throws Exception {
        JsonNode c = campaign();
        seed(c, 1000, 10000);
        long campaignId = c.path("id").asLong();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Integer> cancellationPid = new CompletableFuture<>();
        CompletableFuture<Integer> intakePid = new CompletableFuture<>();
        AtomicInteger first = new AtomicInteger();
        doAnswer(call -> {
            DonationNotice n = call.getArgument(0);
            if ("CAMPAIGN_CANCELLED".equals(n.getKind()) && first.incrementAndGet() == 1) {
                cancellationPid.complete(pid());
                entered.countDown();
                assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
            }
            return delegate(call);
        }).when(notices).save(any(DonationNotice.class));
        doAnswer(call -> {
            DonationNotice n = call.getArgument(0);
            if ("CAMPAIGN_CANCELLED".equals(n.getKind()) && first.incrementAndGet() == 1) {
                cancellationPid.complete(pid());
                entered.countDown();
                assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
            }
            return delegate(call);
        }).when(notices).saveAndFlush(any(DonationNotice.class));
        doAnswer(call -> {
            if (Thread.currentThread().getName().contains("intake")) {
                intakePid.complete(pid());
            }
            return delegate(call);
        }).when(locks).campaign(anyLong(), anyLong(), anyLong(), nullable(Long.class), nullable(Long.class));
        var executor = Executors.newFixedThreadPool(2);
        try {
            var cancel = executor.submit(() -> cancel(c, 200));
            assertThat(entered.await(30, TimeUnit.SECONDS)).isTrue();
            assertThat(cancelCount(campaignId)).isZero();
            var intake = executor.submit(() -> {
                Thread.currentThread().setName("donation-load-intake");
                return finance(reader, "POST", campaignsPath() + "/" + campaignId + "/donations", claim(c, 100), UUID.randomUUID().toString()).status();
            });
            int waiter = intakePid.get(15, TimeUnit.SECONDS);
            int blocker = cancellationPid.get(15, TimeUnit.SECONDS);
            assertThat(waiter).isNotEqualTo(blocker);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            boolean waiting = false;
            while (System.nanoTime() < deadline && !waiting) {
                waiting = Boolean.TRUE.equals(jdbc.queryForObject("select ? = any(pg_blocking_pids(?))", Boolean.class, blocker, waiter));
                Thread.yield();
            }
            assertThat(waiting).as("native PostgreSQL lock wait observed").isTrue();
            release.countDown();
            cancel.get(60, TimeUnit.SECONDS);
            assertThat(intake.get(60, TimeUnit.SECONDS)).isEqualTo(409);
            assertCancellation(campaignId, 1000);
            assertThat(count("select count(*) from donations where campaign_id=?", campaignId)).isEqualTo(10000);
            report("intake-race", Map.of("independentBackendPids", 2, "blockedOnCancellation", true,
                    "cancelHttp", 200, "intakeHttp", 409, "donors", 1000));
        } finally {
            release.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    @Order(4)
    void eightWayFinancialContentionPreservesSingleReceiptAndRefund() throws Exception {
        JsonNode c = campaign();
        String path = campaignsPath() + "/" + c.path("id").asLong() + "/donations";
        String key = UUID.randomUUID().toString();
        long before = count("select count(*) from donations where campaign_id=?", c.path("id").asLong());
        List<Integer> claims = burst(() -> finance(reader, "POST", path, claim(c, 1000), key).status(), null);
        assertThat(claims).containsOnly(201).hasSize(8);
        assertThat(count("select count(*) from donations where campaign_id=?", c.path("id").asLong())).isEqualTo(before + 1);
        long id = jdbc.queryForObject("select max(id) from donations where campaign_id=?", Long.class, c.path("id").asLong());
        assertThat(count("select count(*) from donation_notices where donation_id=? and kind='CREATE_DONATION'", id)).isEqualTo(1);
        assertThat(count("select count(*) from donation_financial_entries where donation_id=? and kind='CREATE_DONATION'", id)).isEqualTo(1);
        JsonNode d = api(reader, "GET", "/api/v1/donations/" + id, null, 200);
        JsonNode p = proof(d, "REVIEW", null);
        var body = bankBody(d, 1000, p, UUID.randomUUID().toString()).put("decision", "CONFIRM_RECEIPT");
        List<Integer> receipt = burst(() -> finance(owner, "POST", "/api/v1/donations/" + id + "/reviews", body, UUID.randomUUID().toString()).status(), DonationFinancialAction.REVIEW);
        oneWinner(receipt);
        assertThat(count("select count(*) from donation_bank_transactions where donation_id=? and direction='IN'", id)).isEqualTo(1);
        assertThat(count("select count(*) from donation_notices where donation_id=? and kind='CONFIRM_RECEIPT'", id)).isEqualTo(1);
        d = api(reader, "GET", "/api/v1/donations/" + id, null, 200);
        assertThat(d.path("version").asLong()).isEqualTo(1);
        JsonNode r = refundRequest(d, 600);
        long requestId = r.at("/entry/refundRequestId").asLong();
        d = approve(r.path("donation"), requestId, 600).path("donation");
        JsonNode refundProof = proof(d, "REFUND_TRANSFER", requestId);
        var transfer = bankBody(d, 200, refundProof, UUID.randomUUID().toString()).put("expectedRequestVersion", 1);
        String transferPath = "/api/v1/donations/" + id + "/refund-requests/" + requestId + "/transfers";
        List<Integer> refunds = burst(() -> finance(owner, "POST", transferPath, transfer, UUID.randomUUID().toString()).status(), DonationFinancialAction.RECORD_REFUND);
        oneWinner(refunds);
        JsonNode after = api(reader, "GET", "/api/v1/donations/" + id, null, 200);
        assertThat(after.path("confirmedAmount").asInt()).isEqualTo(1000);
        assertThat(after.path("refundedAmount").asInt()).isEqualTo(200);
        assertThat(after.path("reservedRefundAmount").asInt()).isEqualTo(400);
        assertThat(after.path("version").asLong()).isEqualTo(d.path("version").asLong() + 1);
        assertThat(count("select count(*) from donation_bank_transactions where donation_id=? and direction='OUT'", id)).isEqualTo(1);
        assertThat(count("select count(*) from donation_notices where donation_id=? and kind='REFUND_TRANSFER'", id)).isEqualTo(1);
        assertThat(count("select count(*) from donation_financial_entries where donation_id=?", id)).isEqualTo(5);
        assertThat(count("select count(*) from donation_commands where donation_id=?", id)).isEqualTo(5);
        report("eight-way", Map.of("workers", 8, "claimReplayHttp201", 8, "receiptWinners", 1,
                "receiptConflicts", 7, "refundWinners", 1, "refundConflicts", 7));
    }

    private List<Integer> burst(CheckedInt task, DonationFinancialAction action) throws Exception {
        Set<Integer> backends = ConcurrentHashMap.newKeySet();
        CyclicBarrier ready = new CyclicBarrier(8);
        CyclicBarrier nativeGate = new CyclicBarrier(8);
        if (action == null) {
            doAnswer(call -> {
                backends.add(pid());
                nativeGate.await(15, TimeUnit.SECONDS);
                return delegate(call);
            }).when(locks).campaign(anyLong(), anyLong(), anyLong(), nullable(Long.class), nullable(Long.class));
        } else {
            doAnswer(call -> {
                backends.add(pid());
                nativeGate.await(15, TimeUnit.SECONDS);
                return delegate(call);
            }).when(access).lock(anyLong(), any(User.class), eq(action));
        }
        var executor = Executors.newFixedThreadPool(8);
        try {
            List<CompletableFuture<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                results.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        ready.await(15, TimeUnit.SECONDS);
                        return task.run();
                    } catch (Exception e) {
                        throw new IllegalStateException("synthetic request failure", e);
                    }
                }, executor));
            }
            List<Integer> codes = new ArrayList<>();
            for (var result : results) {
                codes.add(result.get(60, TimeUnit.SECONDS));
            }
            assertThat(backends).hasSize(8);
            return codes;
        } finally {
            if (action == null) {
                doAnswer(this::delegate).when(locks).campaign(anyLong(), anyLong(), anyLong(), nullable(Long.class), nullable(Long.class));
            } else {
                doAnswer(this::delegate).when(access).lock(anyLong(), any(User.class), eq(action));
            }
            executor.shutdownNow();
            assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private void oneWinner(List<Integer> codes) {
        assertThat(Collections.frequency(codes, 200)).isEqualTo(1);
        assertThat(Collections.frequency(codes, 409)).isEqualTo(7);
    }

    private void seed(JsonNode c, int donors, int contributions) {
        String prefix = "load-" + UUID.randomUUID() + "-";
        tx(() -> {
            jdbc.update("insert into users(created_at,updated_at,email,email_verified,full_name,password_hash,phone_verified,status) "
                    + "select now(),now(),? || g || '@synthetic.invalid',true,'Synthetic load donor',?,false,'ACTIVE' from generate_series(1,?) g",
                    prefix, owner.getPasswordHash(), donors);
            jdbc.update("insert into donations(created_at,updated_at,amount,currency,status,clan_id,donor_id,version,record_origin,campaign_id,"
                    + "fund_account_version_id,confirmed_amount,refunded_amount,reserved_refund_amount,allocated_amount) "
                    + "select timestamp '2026-01-01' + g * interval '1 microsecond',now(),1000,'VND','PENDING',?,u.id,0,'MVP_RECORDED',?,?,0,0,0,0 "
                    + "from generate_series(1,?) g join (select id,row_number() over(order by id) rn from users where email like ?) u on u.rn=((g-1) % ?)+1",
                    clan.getId(), c.path("id").asLong(), c.path("fundAccountVersionId").asLong(), contributions, prefix + "%", donors);
            jdbc.update("insert into donation_financial_entries(created_at,updated_at,donation_id,actor_id,kind,result_version,self_reviewed,amount) "
                    + "select created_at,updated_at,id,donor_id,'CREATE_DONATION',0,false,amount from donations where campaign_id=?", c.path("id").asLong());
            jdbc.update("with source as (select nextval('notifications_id_seq') notification,id donation from donations where campaign_id=?), "
                    + "inserted as (insert into notifications(id,created_at,updated_at,user_id,title,content,type,status) "
                    + "select notification,now(),now(),?,'Donation update','Synthetic load update','DONATION_UPDATE','SENT' from source returning id) "
                    + "insert into donation_notices(created_at,updated_at,donation_id,entry_id,recipient_id,notification_id,source_key,kind,owner_only) "
                    + "select now(),now(),s.donation,e.id,?,s.notification,'ENTRY:' || e.id,'CREATE_DONATION',true "
                    + "from source s join inserted i on i.id=s.notification join donation_financial_entries e on e.donation_id=s.donation and e.result_version=0",
                    c.path("id").asLong(), owner.getId(), owner.getId());
            jdbc.update("insert into notification_deliveries(created_at,updated_at,notification_id,channel,status,sent_at) "
                    + "select now(),now(),n.notification_id,'IN_APP','SENT',now() from donation_notices n join donations d on d.id=n.donation_id where d.campaign_id=?", c.path("id").asLong());
        });
        jdbc.execute("analyze donations");
        jdbc.execute("analyze donation_notices");
        jdbc.execute("analyze notifications");
        assertThat(count("select count(*) from donations where campaign_id=?", c.path("id").asLong())).isEqualTo(contributions);
        assertThat(count("select count(distinct donor_id) from donations where campaign_id=?", c.path("id").asLong())).isEqualTo(donors);
    }

    private void measure(List<Map<String, Object>> metrics, String label, Checked action) throws Exception {
        for (int i = 0; i < 3; i++) {
            action.run();
        }
        double[] times = new double[20];
        long before = stats().getPrepareStatementCount();
        for (int i = 0; i < times.length; i++) {
            long started = System.nanoTime();
            action.run();
            times[i] = millis(started);
        }
        long statements = stats().getPrepareStatementCount() - before;
        Arrays.sort(times);
        metrics.add(Map.of("operation", label, "samples", times.length, "p50Ms", times[9],
                "p95Ms", times[18], "maxMs", times[19], "hibernateStatementsPerRequest", statements / 20.0));
    }

    private void page(User user, String path, long total) throws Exception {
        JsonNode p = api(user, "GET", path, null, 200);
        assertThat(p.path("totalElements").asLong()).isEqualTo(total);
        assertThat(p.path("content").isArray()).isTrue();
        assertThat(p.path("content").size()).isBetween(1, 20);
        assertThat(p.toString()).doesNotContain("@synthetic.invalid", "passwordHash", "accountNumber", "private/donation/");
    }

    private void pagination(long campaignId, int expected) throws Exception {
        // Freeze after cancel and compare all page IDs with one native ordered scope, not only a count.
        List<Long> nativeIds = jdbc.queryForList("select id from donations where campaign_id=? order by created_at desc,id desc", Long.class, campaignId);
        List<Long> seen = new ArrayList<>();
        for (int p = 0; p * 100 < expected; p++) {
            JsonNode page = api(owner, "GET", "/api/v1/clans/" + clan.getId() + "/donations?page=" + p + "&size=100", null, 200);
            assertThat(page.path("totalElements").asInt()).isEqualTo(expected);
            page.path("content").forEach(row -> seen.add(row.path("id").asLong()));
        }
        assertThat(seen).containsExactlyElementsOf(nativeIds);
    }

    private JsonNode cancel(JsonNode c, int status) throws Exception {
        return api(owner, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/cancel",
                Map.of("expectedVersion", c.path("version").asLong(), "reason", "Synthetic load cancellation"), status);
    }

    private long cancelCount(long id) {
        return count("select count(*) from donation_notices n join donations d on d.id=n.donation_id where d.campaign_id=? and n.kind='CAMPAIGN_CANCELLED'", id);
    }

    private void assertCancellation(long id, long donors) {
        assertThat(cancelCount(id)).isEqualTo(donors);
        assertThat(count("select count(distinct n.recipient_id) from donation_notices n join donations d on d.id=n.donation_id where d.campaign_id=? and n.kind='CAMPAIGN_CANCELLED'", id)).isEqualTo(donors);
        assertThat(count("select count(*) from notification_deliveries x join donation_notices n on n.notification_id=x.notification_id "
                + "join donations d on d.id=n.donation_id where d.campaign_id=? and n.kind='CAMPAIGN_CANCELLED' and x.channel='IN_APP' and x.status='SENT'", id)).isEqualTo(donors);
        assertThat(count("select count(*) from donation_notices n join donations d on d.id=n.donation_id join notifications x on x.id=n.notification_id "
                + "where d.campaign_id=? and n.kind='CAMPAIGN_CANCELLED' and (n.owner_only or n.recipient_id<>d.donor_id or x.user_id<>n.recipient_id)", id)).isZero();
    }

    private Statistics stats() {
        return factory.unwrap(SessionFactory.class).getStatistics();
    }
    private double millis(long start) {
        return (System.nanoTime() - start) / 1_000_000.0;
    }
    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }
    private int pid() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
        return em.unwrap(Session.class).doReturningWork(connection -> {
            try (var s = connection.createStatement(); var r = s.executeQuery("select pg_backend_pid()")) {
                r.next();
                return r.getInt(1);
            }
        });
    }
    private Object delegate(InvocationOnMock call) throws Throwable {
        return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
    }
    private void report(String label, Map<String, Object> values) throws Exception {
        Map<String, Object> report = new LinkedHashMap<>(values);
        report.put("case", label);
        report.put("transport", "MockMvc with real JWT filter; not standalone curl");
        report.put("bankProof", "mock only; no real settlement");
        Files.write(Path.of(System.getenv("DONATION01F_OUTPUT"), "load-" + label + ".json"), json.writeValueAsBytes(report));
        System.out.println("DONATION LOAD " + json.writeValueAsString(report));
    }

    @FunctionalInterface
    private interface Checked {
        void run() throws Exception;
    }
    @FunctionalInterface
    private interface CheckedInt {
        int run() throws Exception;
    }

    public static final class Guard implements ExecutionCondition {
        @Override
        public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
            try {
                String url = System.getenv("DB_URL");
                String output = System.getenv("DONATION01F_OUTPUT");
                if (!"true".equals(System.getenv("DONATION_LOAD_VERIFY")) || url == null || output == null
                        || !url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_load")
                        || !url.equals(System.getenv("SPRING_DATASOURCE_URL"))
                        || !"vl_donation01f".equals(System.getenv("DB_USER"))
                        || (System.getProperty("spring.datasource.url") != null && !url.equals(System.getProperty("spring.datasource.url")))) {
                    throw new IllegalStateException("Explicit owned load target required before Spring startup");
                }
                Path root = Path.of(output).toAbsolutePath().normalize();
                if (!root.startsWith(Path.of(System.getenv("TEMP")).toAbsolutePath().normalize())
                        || !root.getFileName().toString().matches("vietlineage-donation01f-[A-Za-z0-9_-]+")
                        || !Path.of("").toAbsolutePath().normalize().equals(root.resolve("source"))) {
                    throw new IllegalStateException("Owned TEMP source required");
                }
                try (var connection = DriverManager.getConnection(url, "vl_donation01f", "")) {
                    connection.setReadOnly(true);
                    if (connection.getMetaData().getDatabaseMajorVersion() != 16
                            || !"PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())) {
                        throw new IllegalStateException("Native PostgreSQL 16 required");
                    }
                    try (var statement = connection.createStatement(); var result = statement.executeQuery("show data_directory")) {
                        result.next();
                        if (!Path.of(result.getString(1)).toAbsolutePath().normalize().equals(root.resolve("pgdata"))) {
                            throw new IllegalStateException("Owned PostgreSQL data directory required");
                        }
                    }
                }
                return ConditionEvaluationResult.enabled("Owned synthetic PostgreSQL 16 load verification");
            } catch (Exception exception) {
                // Never include a JDBC/driver cause or target configuration in test reports.
                throw new IllegalStateException("Donation load safety gate failed before Spring startup");
            }
        }
    }
}
