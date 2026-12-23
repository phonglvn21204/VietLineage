package com.company.project.module.restoration;

import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.restoration.entity.RestorationRequest;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.restoration.exception.RestorationProviderException;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.restoration.repository.RestorationUploadRepository;
import com.company.project.module.restoration.service.RestorationProcessingService;
import com.company.project.module.restoration.service.RestorationStorage;
import com.company.project.module.restoration.service.impl.GeminiRestorationProvider;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import com.company.project.module.subscription.repository.SubscriptionRepository;
import com.company.project.module.subscription.repository.SubscriptionSettingsRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

@SpringBootTest(properties = {"app.restoration.gemini.model=test-image-model", "app.restoration.worker.enabled=false"})
@AutoConfigureMockMvc
class RestorationIntegrationTest extends GenealogyTestFixture {
    @Autowired private RestorationRequestRepository requests;
    @Autowired private RestorationUploadRepository uploads;
    @Autowired private SubscriptionRepository plans;
    @Autowired private SubscriptionOrderRepository orders;
    @Autowired private ClanSubscriptionPeriodRepository periods;
    @Autowired private SubscriptionSettingsRepository settings;
    @Autowired private RestorationProcessingService worker;
    @MockBean private RestorationStorage storage;
    @MockBean private GeminiRestorationProvider provider;
    @SpyBean private AuditLogRepository audits;
    private User owner;
    private Long clanId;
    private ClanSubscriptionPeriod period;
    private String root;
    private byte[] png;
    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();

    @BeforeEach
    void fixture() throws Exception {
        owner = newUser();
        owner.setEmailVerified(true);
        users.saveAndFlush(owner);
        var clan = newClan(owner);
        clanId = clan.getId();
        root = "/api/v1/clans/" + clanId;
        var s = settings.findById(1L).orElseThrow();
        s.setRetroRequestsEnabled(true);
        settings.saveAndFlush(s);
        var plan = plans.saveAndFlush(Subscription.builder().code("R_" + UUID.randomUUID()).name("Test")
                .price(new BigDecimal("12000")).currency("VND").durationDays(30).build());
        var order = orders.saveAndFlush(SubscriptionOrder.builder().buyer(owner).clan(clan).subscription(plan)
                .orderCode("R" + UUID.randomUUID()).amount(new BigDecimal("12000")).currency("VND")
                .orderState(SubscriptionOrderState.PAID).idempotencyKey(UUID.randomUUID().toString()).requestDigest("test")
                .planVersion(0L).planCodeSnapshot(plan.getCode()).durationDaysSnapshot(30).maxTreesSnapshot(100)
                .maxMembersSnapshot(100000).maxRetroRestorationsSnapshot(1).paymentExpiresAt(Instant.now().plusSeconds(900)).build());
        period = periods.saveAndFlush(ClanSubscriptionPeriod.builder().clan(clan).order(order)
                .startsAt(Instant.now().minusSeconds(60)).endsAt(Instant.now().plusSeconds(86400)).build());
        try (var bytes = new ByteArrayOutputStream()) {
            ImageIO.write(new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB), "png", bytes);
            png = bytes.toByteArray();
        }
        objects.clear();
        when(provider.code()).thenReturn("GEMINI");
        when(provider.ready(any())).thenReturn(true);
        when(provider.restore(any(), any(), any())).thenReturn(png);
        when(storage.upload(anyString(), anyString(), anyLong())).thenAnswer(call -> file("PUT"));
        when(storage.download(anyString())).thenAnswer(call -> file("GET"));
        when(storage.readUpload(anyString(), anyString(), anyLong())).thenReturn(png);
        when(storage.read(anyString())).thenAnswer(call -> Optional.ofNullable(objects.get(call.getArgument(0))));
        doAnswer(call -> {
            objects.putIfAbsent(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(storage).write(anyString(), any(), anyString());
    }

    @AfterEach
    void restoreSettings() {
        reset(audits);
        var s = settings.findById(1L).orElseThrow();
        s.setRetroRequestsEnabled(false);
        settings.saveAndFlush(s);
    }

    @Test
    void serviceUnavailableRetriesKeepOneReservationAndEventuallyComplete() throws Exception {
        long id = create(source(), "restore-503-success", 202).path("requestId").asLong();
        when(provider.restore(any(), any(), any()))
                .thenThrow(new RestorationProviderException("PROVIDER_HTTP_503", false))
                .thenReturn(png);

        worker.process(id);
        assertThat(detail(id).path("status").asText()).isEqualTo("PENDING");
        assertThat(usage().path("reserved").asLong()).isEqualTo(1);
        assertThat(usage().path("consumed").asLong()).isZero();
        worker.process(id); // The persisted delay must prevent an immediate second dispatch.
        verify(provider, times(1)).restore(any(), any(), any());
        makeRetryDue(id);
        worker.process(id);
        worker.process(id);
        assertThat(detail(id).path("status").asText()).isEqualTo("DONE");
        assertThat(usage().path("reserved").asLong()).isZero();
        assertThat(usage().path("consumed").asLong()).isEqualTo(1);
        verify(provider, times(2)).restore(any(), any(), any());
    }

    private void makeRetryDue(long id) {
        var row = requests.findById(id).orElseThrow();
        row.setNextAttemptAt(Instant.now().minusSeconds(1));
        requests.saveAndFlush(row);
    }

    @Test
    void repeated503ReleasesOnceAfterThreeRetriesAndAllowsManualRetry() throws Exception {
        long id = create(source(), "restore-503-exhausted", 202).path("requestId").asLong();
        when(provider.restore(any(), any(), any()))
                .thenThrow(new RestorationProviderException("PROVIDER_HTTP_503", false));
        for (int attempt = 0; attempt < 4; attempt++) {
            makeRetryDue(id);
            worker.process(id);
            if (attempt < 3) {
                assertThat(detail(id).path("status").asText()).isEqualTo("PENDING");
                assertThat(usage().path("reserved").asLong()).isEqualTo(1);
            }
        }
        worker.process(id);
        worker.reconcile(id);
        assertThat(detail(id).path("status").asText()).isEqualTo("FAILED");
        assertThat(detail(id).path("errorCode").asText()).isEqualTo("PROVIDER_503_RETRIES_EXHAUSTED");
        assertThat(detail(id).path("quotaState").asText()).isEqualTo("RELEASED");
        assertThat(usage().path("reserved").asLong()).isZero();
        assertThat(usage().path("consumed").asLong()).isZero();
        assertThat(usage().path("remaining").asLong()).isEqualTo(1);
        verify(provider, times(4)).restore(any(), any(), any());
        JsonNode retry = send(owner, "POST", root + "/restoration-requests/" + id + "/retry",
                null, "restore-503-manual", 202);
        assertThat(retry.path("requestId").asLong()).isNotEqualTo(id);
        assertThat(usage().path("reserved").asLong()).isEqualTo(1);
    }

    @Test
    void legacyUnknown503IsRequeuedOnceWithoutAnotherReservation() throws Exception {
        long id = create(source(), "restore-503-legacy", 202).path("requestId").asLong();
        var row = requests.findById(id).orElseThrow();
        row.setStatus(RestorationStatus.UNKNOWN);
        row.setFailureCode("PROVIDER_HTTP_503");
        row.setDispatchedAt(Instant.now().minusSeconds(240));
        row.setDispatchToken("legacy-503-token");
        row.setResultKey("legacy-503-result");
        row.setAttemptCount(3);
        requests.saveAndFlush(row);

        worker.reconcile(id);
        worker.reconcile(id);
        assertThat(detail(id).path("status").asText()).isEqualTo("PENDING");
        assertThat(usage().path("reserved").asLong()).isEqualTo(1);
        verify(provider, times(0)).restore(any(), any(), any());
        makeRetryDue(id);
        worker.process(id);
        assertThat(detail(id).path("status").asText()).isEqualTo("DONE");
        assertThat(usage().path("consumed").asLong()).isEqualTo(1);
        verify(provider, times(1)).restore(any(), any(), any());
    }

    @Test
    void timeoutAfter503DoesNotReuseThePreviousFailureAsPermissionToResubmit() throws Exception {
        long id = create(source(), "restore-503-timeout", 202).path("requestId").asLong();
        when(provider.restore(any(), any(), any()))
                .thenThrow(new RestorationProviderException("PROVIDER_HTTP_503", false))
                .thenThrow(new RestorationProviderException("PROVIDER_OUTCOME_UNKNOWN", false));
        worker.process(id);
        makeRetryDue(id);
        worker.process(id);
        var row = requests.findById(id).orElseThrow();
        row.setDispatchedAt(Instant.now().minusSeconds(240));
        requests.saveAndFlush(row);
        worker.reconcile(id);
        worker.process(id);
        assertThat(detail(id).path("status").asText()).isEqualTo("UNKNOWN");
        assertThat(detail(id).path("errorCode").asText()).isEqualTo("PROVIDER_OUTCOME_UNKNOWN");
        assertThat(usage().path("reserved").asLong()).isEqualTo(1);
        verify(provider, times(2)).restore(any(), any(), any());
    }

    @Test
    void cancellationDuring503BackoffReleasesQuotaAndPreventsRetry() throws Exception {
        long id = create(source(), "restore-503-cancel", 202).path("requestId").asLong();
        when(provider.restore(any(), any(), any()))
                .thenThrow(new RestorationProviderException("PROVIDER_HTTP_503", false));
        worker.process(id);
        send(owner, "POST", root + "/restoration-requests/" + id + "/cancel",
                "{\"expectedVersion\":" + detail(id).path("version").asLong() + "}", null, 200);
        makeRetryDue(id);
        worker.process(id);
        assertThat(detail(id).path("status").asText()).isEqualTo("CANCELLED");
        assertThat(usage().path("reserved").asLong()).isZero();
        verify(provider, times(1)).restore(any(), any(), any());
    }

    @Test
    void competingWorkersCannotSpendTwoRetriesForTheSame503() throws Exception {
        long id = create(source(), "restore-503-concurrent", 202).path("requestId").asLong();
        when(provider.restore(any(), any(), any()))
                .thenThrow(new RestorationProviderException("PROVIDER_HTTP_503", false));
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> { start.await(); worker.process(id); return true; });
            var second = pool.submit(() -> { start.await(); worker.process(id); return true; });
            start.countDown();
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(detail(id).path("status").asText()).isEqualTo("PENDING");
        assertThat(usage().path("reserved").asLong()).isEqualTo(1);
        verify(provider, times(1)).restore(any(), any(), any());
    }

    @Test
    void uploadQueueSuccessDownloadConsumesOnceAndUsesSnapshot() throws Exception {
        JsonNode source = source();
        JsonNode job = create(source, "restoration-success", 202);
        long id = job.path("requestId").asLong();
        assertThat(usage().path("reserved").asLong()).isEqualTo(1);
        worker.process(id);
        worker.process(id);
        assertThat(detail(id).path("status").asText()).isEqualTo("DONE");
        assertThat(usage().path("consumed").asLong()).isEqualTo(1);
        assertThat(usage().path("reserved").asLong()).isZero();
        send(owner, "GET", root + "/restoration-requests/" + id + "/result", null, null, 200);
        send(owner, "GET", root + "/restoration-requests/" + id + "/original", null, null, 200);
        assertThat(send(owner, "GET", root + "/subscription/usage", null, null, 200).at("/retro/consumed").asLong()).isEqualTo(1);
        verify(provider, times(1)).restore(any(), any(), any());
    }

    @Test
    void standalonePurchasedCreditsWorkWithoutActiveSubscription() throws Exception {
        period.setEndsAt(Instant.now().minusSeconds(1));
        periods.saveAndFlush(period);
        var original = period.getOrder();
        orders.saveAndFlush(SubscriptionOrder.builder().buyer(owner).clan(period.getClan())
                .subscription(original.getSubscription()).orderCode("R" + UUID.randomUUID())
                .amount(new BigDecimal("12000")).currency("VND")
                .orderState(SubscriptionOrderState.PAID).idempotencyKey(UUID.randomUUID().toString())
                .requestDigest("standalone").planVersion(0L).planCodeSnapshot("AI_CREDITS")
                .durationDaysSnapshot(30).maxTreesSnapshot(0).maxMembersSnapshot(0)
                .maxRetroRestorationsSnapshot(2).paymentExpiresAt(Instant.now().plusSeconds(900)).build());
        assertThat(usage().path("remaining").asLong()).isEqualTo(2);
        long first = create(source(), "standalone-first", 202).path("requestId").asLong();
        assertThat(requests.findById(first).orElseThrow().getSubscriptionPeriodId()).isNull();
        assertThat(usage().path("remaining").asLong()).isEqualTo(1);
    }


    @Test
    void lastSlotIdempotencyAndDisabledReplay() throws Exception {
        var source = source();
        long id = create(source, "restoration-replay", 202).path("requestId").asLong();
        create(source, "restoration-second", 409);
        var s = settings.findById(1L).orElseThrow();
        s.setRetroRequestsEnabled(false);
        settings.saveAndFlush(s);
        assertThat(create(source, "restoration-replay", 202).path("requestId").asLong()).isEqualTo(id);
        send(owner, "POST", root + "/restoration-requests",
                body(source).replace("RESTORE", "RESTORE_AND_COLORIZE"), "restoration-replay", 409);
        assertThat(usage().path("reserved").asLong()).isEqualTo(1);
        verify(provider, times(0)).restore(any(), any(), any());
    }

    @Test
    void definitiveFailureAndCancellationReleaseButTimeoutDoesNot() throws Exception {
        var source = source();
        long cancelled = create(source, "restoration-cancel", 202).path("requestId").asLong();
        send(owner, "POST", root + "/restoration-requests/" + cancelled + "/cancel", "{\"expectedVersion\":0}", null, 200);
        worker.process(cancelled);
        when(provider.restore(any(), any(), any())).thenThrow(new RestorationProviderException("PROVIDER_NO_IMAGE", true));
        long failed = create(source, "restoration-failed", 202).path("requestId").asLong();
        worker.process(failed);
        assertThat(detail(failed).path("quotaState").asText()).isEqualTo("RELEASED");
        doThrow(new RestorationProviderException("PROVIDER_OUTCOME_UNKNOWN", false))
                .when(provider).restore(any(), any(), any());
        long uncertain = create(source, "restoration-unknown", 202).path("requestId").asLong();
        worker.process(uncertain);
        worker.process(uncertain);
        assertThat(detail(uncertain).path("status").asText()).isEqualTo("UNKNOWN");
        assertThat(usage().path("reserved").asLong()).isEqualTo(1);
        verify(provider, times(2)).restore(any(), any(), any());
    }


    @Test
    void storageAcknowledgementLossRecoversSameOutputWithoutResubmit() throws Exception {
        long id = create(source(), "restoration-recover", 202).path("requestId").asLong();
        doAnswer(call -> {
            String key = call.getArgument(0);
            objects.putIfAbsent(key, call.getArgument(1));
            if (key.contains("/result/")) {
                throw new IllegalStateException("synthetic lost acknowledgement");
            }
            return null;
        }).when(storage).write(anyString(), any(), anyString());
        worker.process(id);
        assertThat(detail(id).path("status").asText()).isEqualTo("UNKNOWN");
        var row = requests.findById(id).orElseThrow();
        row.setDispatchedAt(Instant.now().minusSeconds(240));
        requests.saveAndFlush(row);
        worker.reconcile(id);
        worker.reconcile(id);
        assertThat(detail(id).path("status").asText()).isEqualTo("DONE");
        assertThat(usage().path("consumed").asLong()).isEqualTo(1);
        verify(provider, times(1)).restore(any(), any(), any());
    }

    @Test
    void ownerRevocationBeforeDispatchReleasesAndAdminCannotReadImages() throws Exception {
        long id = create(source(), "restoration-access", 202).path("requestId").asLong();
        owner.setStatus(UserStatus.INACTIVE);
        users.saveAndFlush(owner);
        worker.process(id);
        assertThat(requests.findById(id).orElseThrow().getQuotaState()).isEqualTo(RestorationQuotaState.RELEASED);
        User admin = newUser();
        admin.setEmailVerified(true);
        admin.setPlatformRole(PlatformRole.PLATFORM_ADMIN);
        users.saveAndFlush(admin);
        var metadata = send(admin, "GET", "/api/v1/admin/restoration-requests?clanId=" + clanId, null, null, 200);
        assertThat(metadata.toString()).doesNotContain("fileUrl", "sourceKey", "resultKey", "apiKey");
        send(admin, "GET", root + "/restoration-requests/" + id + "/original", null, null, 403);
        verify(provider, times(0)).restore(any(), any(), any());
    }

    @Test
    void auditFailureRollsBackReservation() throws Exception {
        var source = source();
        doThrow(new IllegalStateException("synthetic audit failure")).when(audits).saveAndFlush(any());
        create(source, "restoration-audit-fail", 500);
        reset(audits);
        assertThat(usage().path("reserved").asLong()).isZero();
        create(source, "restoration-audit-fail", 202);
    }

    @Test
    void twoConcurrentRequestsCannotSpendLastSlotTwice() throws Exception {
        var source = source();
        User member = activeMember();
        var memberSource = source(member);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> { start.await(); return rawStatus(source, "concurrent-restoration-a"); });
            var b = pool.submit(() -> { start.await(); return rawStatus(member, memberSource, "concurrent-restoration-b"); });
            start.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(202, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(usage().path("reserved").asLong()).isEqualTo(1);
    }

    @Test
    void priorPeriodCompletionDoesNotConsumeRenewalQuota() throws Exception {
        long id = create(source(), "restoration-old-period", 202).path("requestId").asLong();
        period.setEndsAt(Instant.now().minusSeconds(1));
        periods.saveAndFlush(period);
        var renewal = orders.saveAndFlush(SubscriptionOrder.builder().buyer(owner).clan(period.getClan())
                .subscription(period.getOrder().getSubscription()).orderCode("R" + UUID.randomUUID())
                .amount(new BigDecimal("12000")).currency("VND").orderState(SubscriptionOrderState.PAID)
                .idempotencyKey(UUID.randomUUID().toString()).requestDigest("renewal")
                .planVersion(0L).planCodeSnapshot("RENEWAL").durationDaysSnapshot(365).maxTreesSnapshot(100)
                .maxMembersSnapshot(100000).maxRetroRestorationsSnapshot(2)
                .paymentExpiresAt(Instant.now().plusSeconds(900)).build());
        periods.saveAndFlush(ClanSubscriptionPeriod.builder().clan(period.getClan()).order(renewal)
                .startsAt(Instant.now().minusMillis(1)).endsAt(Instant.now().plusSeconds(365L * 86400)).build());
        worker.process(id);
        assertThat(usage().path("remaining").asLong()).isEqualTo(2);
        assertThat(usage().path("consumed").asLong()).isZero();
        assertThat(send(owner, "GET", root + "/restoration-usage?periodId=" + period.getId(), null, null, 200)
                .path("consumed").asLong()).isEqualTo(1);
    }

    @Test
    void concurrentWorkersDispatchExactlyOnceWithoutHoldingTransactionDuringProviderCall() throws Exception {
        long id = create(source(), "restoration-two-workers", 202).path("requestId").asLong();
        var entered = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        when(provider.restore(any(), any(), any())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            entered.countDown();
            assertThat(finish.await(10, TimeUnit.SECONDS)).isTrue();
            return png;
        });
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> worker.process(id));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            var second = pool.submit(() -> worker.process(id));
            second.get(10, TimeUnit.SECONDS);
            finish.countDown();
            first.get(10, TimeUnit.SECONDS);
        } finally {
            finish.countDown();
            pool.shutdownNow();
        }
        assertThat(detail(id).path("quotaState").asText()).isEqualTo("CONSUMED");
        verify(provider, times(1)).restore(any(), any(), any());
    }

    @Test
    void accessLostAfterDispatchStillSettlesCostButBlocksDownload() throws Exception {
        long id = create(source(), "restoration-owner-changed", 202).path("requestId").asLong();
        when(provider.restore(any(), any(), any())).thenAnswer(call -> {
            var current = users.findById(owner.getId()).orElseThrow();
            current.setStatus(UserStatus.INACTIVE);
            users.saveAndFlush(current);
            return png;
        });
        worker.process(id);
        assertThat(requests.findById(id).orElseThrow().getQuotaState()).isEqualTo(RestorationQuotaState.CONSUMED);
        send(owner, "GET", root + "/restoration-requests/" + id + "/result", null, null, 401);
    }

    @Test
    void uploadValidationScopeAndPendingLimit() throws Exception {
        send(null, "GET", root + "/restoration-usage", null, null, 401);
        send(newUser(), "POST", root + "/restoration-uploads",
                "{\"contentType\":\"image/png\",\"fileSize\":100}", null, 403);
        send(owner, "POST", root + "/restoration-uploads",
                "{\"contentType\":\"image/svg+xml\",\"fileSize\":100}", null, 400);
        send(owner, "POST", root + "/restoration-requests",
                "{\"uploadId\":1,\"uploadVersion\":0,\"mode\":\"RESTORE\",\"provider\":\"FAKE\"}", "invalid-body-key", 400);
        for (int i = 0; i < 3; i++) {
            send(owner, "POST", root + "/restoration-uploads",
                    "{\"contentType\":\"image/png\",\"fileSize\":" + png.length + "}", null, 201);
        }
        send(owner, "POST", root + "/restoration-uploads",
                "{\"contentType\":\"image/png\",\"fileSize\":" + png.length + "}", null, 429);
    }

    @Test
    void activeMemberCanRestoreOwnPhotosUsingSharedClanCredits() throws Exception {
        User member = activeMember();
        var source = source(member);
        long id = send(member, "POST", root + "/restoration-requests", body(source), "member-first", 202)
                .path("requestId").asLong();
        assertThat(usage().path("reserved").asLong()).isEqualTo(1);
        assertThat(send(member, "GET", root + "/restoration-requests", null, null, 200)
                .path("totalElements").asLong()).isEqualTo(1);
        assertThat(send(owner, "GET", root + "/restoration-requests", null, null, 200)
                .path("totalElements").asLong()).isZero();
        User other = activeMember();
        for (User viewer : List.of(owner, other)) {
            send(viewer, "GET", root + "/restoration-requests/" + id, null, null, 404);
            send(viewer, "GET", root + "/restoration-requests/" + id + "/original", null, null, 404);
            send(viewer, "POST", root + "/restoration-requests/" + id + "/cancel", "{\"expectedVersion\":0}", null, 404);
            send(viewer, "POST", root + "/restoration-requests/" + id + "/retry", null, "private-retry", 404);
            send(viewer, "POST", root + "/restoration-requests", body(source), "private-source", 404);
        }
        create(source(), "owner-shared-limit", 409);
        send(member, "POST", root + "/restoration-requests/" + id + "/cancel", "{\"expectedVersion\":0}", null, 200);
        long next = send(member, "POST", root + "/restoration-requests", body(source), "member-next", 202)
                .path("requestId").asLong();
        when(provider.restore(any(), any(), any())).thenThrow(new RestorationProviderException("PROVIDER_NO_IMAGE", true));
        worker.process(next);
        long retried = send(member, "POST", root + "/restoration-requests/" + next + "/retry", null, "member-retry", 202)
                .path("requestId").asLong();
        doReturn(png).when(provider).restore(any(), any(), any());
        worker.process(retried);
        assertThat(send(member, "GET", root + "/restoration-requests/" + retried, null, null, 200)
                .path("status").asText()).isEqualTo("DONE");
        send(member, "GET", root + "/restoration-requests/" + retried + "/result", null, null, 200);
        send(member, "GET", root + "/restoration-requests/" + retried + "/original", null, null, 200);
        send(other, "GET", root + "/restoration-requests/" + retried + "/result", null, null, 404);
        assertThat(usage().path("consumed").asLong()).isEqualTo(1);
    }

    @Test
    void membershipIsRequiredAtAdmissionAndAgainBeforeDispatch() throws Exception {
        User member = activeMember();
        var source = source(member);
        long id = send(member, "POST", root + "/restoration-requests", body(source), "member-revoked", 202)
                .path("requestId").asLong();
        var membership = memberships.findByUserIdAndClanId(member.getId(), clanId).orElseThrow();
        membership.setStatus(MembershipStatus.INACTIVE);
        memberships.saveAndFlush(membership);
        send(member, "GET", root + "/restoration-usage", null, null, 403);
        send(member, "GET", root + "/restoration-requests/" + id + "/original", null, null, 403);
        send(member, "POST", root + "/restoration-uploads", "{\"contentType\":\"image/png\",\"fileSize\":100}", null, 403);
        worker.process(id);
        assertThat(requests.findById(id).orElseThrow().getQuotaState()).isEqualTo(RestorationQuotaState.RELEASED);
        verify(provider, times(0)).restore(any(), any(), any());
        User outsider = newUser();
        outsider.setEmailVerified(true);
        users.saveAndFlush(outsider);
        send(outsider, "GET", root + "/restoration-usage", null, null, 403);
        member.setEmailVerified(false);
        users.saveAndFlush(member);
        membership.setStatus(MembershipStatus.ACTIVE);
        memberships.saveAndFlush(membership);
        send(member, "GET", root + "/restoration-usage", null, null, 403);
    }

    private User activeMember() {
        User member = newUser();
        member.setEmailVerified(true);
        users.saveAndFlush(member);
        membership(member, clans.findById(clanId).orElseThrow(), MembershipStatus.ACTIVE);
        return member;
    }

    @Test
    void savesOwnResultOnceAndAlbumReadersGetSignedImageWithoutOriginalAccess() throws Exception {
        User member = activeMember();
        long album = newAlbum(owner, root);
        long job = send(member, "POST", root + "/restoration-requests", body(source(member)),
                "album-result", 202).path("requestId").asLong();
        String path = root + "/restoration-requests/" + job;
        String body = "{\"albumId\":" + album + "}";
        send(member, "POST", path + "/album", body, null, 409);
        worker.process(job);
        send(owner, "POST", path + "/album", body, null, 404);
        var saved = send(member, "POST", path + "/album", body, null, 200);
        long asset = saved.path("savedMediaAssetId").asLong();
        assertThat(saved.path("savedAlbumId").asLong()).isEqualTo(album);
        assertThat(asset).isPositive();
        assertThat(send(member, "POST", path + "/album", body, null, 200)).isEqualTo(saved);
        var detail = send(owner, "GET", root + "/media-albums/" + album, null, null, 200);
        assertThat(detail.path("assetCount").asLong()).isEqualTo(1);
        assertThat(detail.at("/assets/content/0/fileUrl").asText()).isEqualTo("restoration-result:" + job);
        assertThat(detail.at("/assets/content/0/viewUrl").asText()).isEqualTo(file("GET").url());
        assertThat(detail.at("/assets/content/0/caption").asText()).isEqualTo("Ảnh phục hồi bằng AI");
        send(owner, "GET", root + "/media-assets/" + asset + "/download-url", null, null, 200);
        send(owner, "GET", path + "/original", null, null, 404);
        send(member, "GET", path + "/original", null, null, 200);
        assertThat(send(member, "GET", path, null, null, 200).path("savedAlbumId").asLong()).isEqualTo(album);
        assertThat(usage().path("consumed").asLong()).isEqualTo(1);
        send(newUser(), "GET", root + "/media-assets/" + asset + "/download-url", null, null, 404);
        long otherAlbum = newAlbum(owner, root);
        send(member, "POST", path + "/album", "{\"albumId\":" + otherAlbum + "}", null, 409);
        send(owner, "DELETE", root + "/media-assets/" + asset, null, null, 204);
        send(owner, "GET", root + "/media-assets/" + asset + "/download-url", null, null, 404);
        assertThat(send(member, "GET", path, null, null, 200).path("savedAlbumId").isNull()).isTrue();
        send(member, "GET", path + "/result", null, null, 200);
        assertThat(send(member, "POST", path + "/album", body, null, 200)
                .path("savedMediaAssetId").asLong()).isEqualTo(asset);
    }

    @Test
    void rejectsCrossClanAlbumsRevokedMembershipAndUntrustedSavePayloads() throws Exception {
        User member = activeMember();
        long album = newAlbum(owner, root);
        long job = send(member, "POST", root + "/restoration-requests", body(source(member)),
                "album-validation", 202).path("requestId").asLong();
        worker.process(job);
        String path = root + "/restoration-requests/" + job + "/album";
        User outsider = newUser();
        var otherClan = newClan(outsider);
        long otherAlbum = newAlbum(outsider, "/api/v1/clans/" + otherClan.getId());
        send(member, "POST", path, "{\"albumId\":" + otherAlbum + "}", null, 404);
        for (String invalid : List.of("{}", "{\"albumId\":0}", "{\"albumId\":\"1\"}",
                "{\"albumId\":1,\"albumId\":2}", "{\"albumId\":1,\"fileUrl\":\"https://example.test/image.png\"}")) {
            send(member, "POST", path, invalid, null, 400);
        }
        var membership = memberships.findByUserIdAndClanId(member.getId(), clanId).orElseThrow();
        membership.setStatus(MembershipStatus.REMOVED);
        memberships.saveAndFlush(membership);
        send(member, "POST", path, "{\"albumId\":" + album + "}", null, 403);
        assertThat(send(owner, "GET", root + "/media-albums/" + album, null, null, 200)
                .path("assetCount").asLong()).isZero();
    }

    private long newAlbum(User caller, String clanRoot) throws Exception {
        return send(caller, "POST", clanRoot + "/media-albums", "{\"name\":\"Album " + UUID.randomUUID()
                + "\"}", null, 201).path("id").asLong();
    }

    private int rawStatus(JsonNode source, String key) throws Exception {
        return rawStatus(owner, source, key);
    }

    private int rawStatus(User caller, JsonNode source, String key) throws Exception {
        return mvc.perform(request(HttpMethod.POST, root + "/restoration-requests").header("Authorization", bearer(caller))
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body(source)))
                .andReturn().getResponse().getStatus();
    }

    private JsonNode source() throws Exception {
        return source(owner);
    }

    private JsonNode source(User caller) throws Exception {
        var ticket = send(caller, "POST", root + "/restoration-uploads",
                "{\"contentType\":\"image/png\",\"fileSize\":" + png.length + "}", null, 201);
        return send(caller, "POST", root + "/restoration-uploads/" + ticket.path("uploadId").asLong() + "/finalize",
                "{\"expectedVersion\":" + ticket.path("version").asLong() + "}", null, 200);
    }

    private String body(JsonNode source) {
        return "{\"uploadId\":" + source.path("uploadId").asLong() + ",\"uploadVersion\":"
                + source.path("version").asLong() + ",\"mode\":\"RESTORE\"}";
    }

    private JsonNode create(JsonNode source, String key, int expected) throws Exception {
        return send(owner, "POST", root + "/restoration-requests", body(source), key, expected);
    }

    private JsonNode usage() throws Exception {
        return send(owner, "GET", root + "/restoration-usage", null, null, 200);
    }

    private JsonNode detail(long id) throws Exception {
        return send(owner, "GET", root + "/restoration-requests/" + id, null, null, 200);
    }

    private PrivateMediaFileResponse file(String method) {
        return new PrivateMediaFileResponse("https://private.example.test/object", method, Instant.now().plusSeconds(60), Map.of());
    }

    private JsonNode send(User caller, String method, String path, String body, String key, int expected) throws Exception {
        MockHttpServletRequestBuilder req = request(HttpMethod.valueOf(method), path);
        if (caller != null) {
            req.header("Authorization", bearer(caller));
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        if (key != null) {
            req.header("Idempotency-Key", key);
        }
        var response = mvc.perform(req).andReturn().getResponse();
        assertThat(response.getStatus()).as(method + " " + path + ": " + response.getContentAsString()).isEqualTo(expected);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        return expected == 204 ? json.nullNode() : json.readTree(response.getContentAsByteArray()).path("data");
    }
}
