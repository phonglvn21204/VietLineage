package com.company.project.module.restoration.service.impl;

import com.company.project.common.security.PlatformAdminAccess;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.restoration.dto.request.RestorationCreateRequest;
import com.company.project.module.restoration.dto.request.RestorationUploadRequest;
import com.company.project.module.restoration.entity.RestorationRequest;
import com.company.project.module.restoration.entity.RestorationUpload;
import com.company.project.module.restoration.enums.RestorationMode;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.restoration.enums.RestorationUploadStatus;
import com.company.project.module.restoration.dto.response.RestorationUsageResponse;
import com.company.project.module.restoration.model.RestorationProviderConfig;
import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.restoration.repository.RestorationUploadRepository;
import com.company.project.module.restoration.service.RestorationStorage;
import com.company.project.module.restoration.support.RestorationAccess;
import com.company.project.module.restoration.support.RestorationJournal;
import com.company.project.module.restoration.support.RestorationProviders;
import com.company.project.module.restoration.support.RestorationQuotaReader;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.subscription.support.SubscriptionPolicy;
import com.company.project.module.subscription.entity.SubscriptionSettings;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.nio.charset.StandardCharsets;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

/** Public service decisions with mocked ports; database locking is not asserted by this class. */
class RestorationServiceBoundaryTest {
    private final RestorationAccess access = mock(RestorationAccess.class);
    private final PlatformAdminAccess admin = mock(PlatformAdminAccess.class);
    private final RestorationUploadRepository uploads = mock(RestorationUploadRepository.class);
    private final RestorationRequestRepository requests = mock(RestorationRequestRepository.class);
    private final RestorationStorage storage = mock(RestorationStorage.class);
    private final RestorationProviders providers = mock(RestorationProviders.class);
    private final RestorationQuotaReader quota = mock(RestorationQuotaReader.class);
    private final SubscriptionPolicy policy = mock(SubscriptionPolicy.class);
    private final RestorationJournal journal = mock(RestorationJournal.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final EntityManager em = mock(EntityManager.class);
    private final MediaAssetRepository media = mock(MediaAssetRepository.class);
    private final RestorationServiceImpl service = new RestorationServiceImpl(access, admin, uploads, requests,
            media, storage, providers, quota, policy, journal, mock(AuditLogService.class),
            em, manager);
    private RestorationUpload upload;
    private RestorationRequest request;

    @BeforeEach
    void setup() {
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(access.caller()).thenReturn(3L);
        upload = new RestorationUpload();
        upload.setId(4L);
        upload.setVersion(0L);
        upload.setClanId(2L);
        upload.setUploaderId(3L);
        upload.setStatus(RestorationUploadStatus.PENDING);
        upload.setExpiresAt(Instant.now().plusSeconds(300));
        upload.setChecksum("synthetic-checksum");
        when(uploads.findById(4L)).thenReturn(Optional.of(upload));
        request = RestorationRequest.builder().id(1L).version(0L).clanId(2L).sourceUploadId(4L)
                .requester(User.builder().id(3L).build()).status(RestorationStatus.PENDING)
                .quotaState(RestorationQuotaState.RESERVED).mode(RestorationMode.RESTORE).build();
        when(requests.findById(1L)).thenReturn(Optional.of(request));
    }

    @ParameterizedTest
    @MethodSource("badUploads")
    void invalidUploadCannotAllocateATicket(RestorationUploadRequest input) {
        assertError("RESTORATION_INVALID_REQUEST", () -> service.upload(2L, input));
        verifyNoInteractions(storage, providers, quota);
        verify(uploads, never()).saveAndFlush(any());
    }

    static Stream<Arguments> badUploads() {
        return Stream.of(Arguments.of((Object) null), Arguments.of(new RestorationUploadRequest("image/png", 0)),
                Arguments.of(new RestorationUploadRequest("image/png", 10485761)),
                Arguments.of(new RestorationUploadRequest("image/webp", 1)));
    }

    @ParameterizedTest
    @MethodSource("badCreates")
    void invalidCreateCannotReserveQuota(RestorationCreateRequest input) {
        assertError("RESTORATION_INVALID_REQUEST", () -> service.create(2L, input, "synthetic-key"));
        verifyNoInteractions(storage, providers, quota, policy);
        verify(requests, never()).saveAndFlush(any());
    }

    static Stream<Arguments> badCreates() {
        return Stream.of(Arguments.of((Object) null), Arguments.of(new RestorationCreateRequest(0, 0, RestorationMode.RESTORE)),
                Arguments.of(new RestorationCreateRequest(4, -1, RestorationMode.RESTORE)),
                Arguments.of(new RestorationCreateRequest(4, 0, null)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"version", "expired", "leased"})
    void finalizationCannotReadStorageUntilTicketVersionAndLeaseAreCurrent(String stale) {
        switch (stale) {
            case "version" -> upload.setVersion(1L);
            case "expired" -> upload.setExpiresAt(Instant.now().minusSeconds(1));
            case "leased" -> upload.setLeaseUntil(Instant.now().plusSeconds(60));
            default -> throw new IllegalArgumentException(stale);
        }
        assertError("RESTORATION_UPLOAD_STATE", () -> service.finalizeUpload(2L, 4L, 0));
        assertThat(upload.getStatus()).isEqualTo(RestorationUploadStatus.PENDING);
        assertThat(upload.getClaimToken()).isNull();
        verifyNoInteractions(storage, providers);
    }

    @Test
    void verifiedUploadReplayDoesNotReadOrWriteItsPrivateObjectAgain() {
        upload.setStatus(RestorationUploadStatus.VERIFIED);
        var result = service.finalizeUpload(2L, 4L, 0);
        assertThat(result.uploadId()).isEqualTo(4L);
        assertThat(result.status()).isEqualTo(RestorationUploadStatus.VERIFIED);
        verifyNoInteractions(storage, providers);
    }

    @Test
    void successfulUploadVerificationStoresNormalizedImageAndClearsLease() throws Exception {
        upload.setSourceKey("synthetic-pending");
        upload.setContentType("image/png");
        byte[] original = png();
        upload.setFileSize(original.length);
        when(storage.readUpload(anyString(), eq("image/png"), eq((long) original.length))).thenReturn(original);
        when(media.saveAndFlush(any())).thenReturn(MediaAsset.builder().id(9L).build());

        var result = service.finalizeUpload(2L, 4L, 0);

        assertThat(result.status()).isEqualTo(RestorationUploadStatus.VERIFIED);
        assertThat(upload.getMediaAssetId()).isEqualTo(9L);
        assertThat(upload.getChecksum()).isNotBlank();
        assertThat(upload.getClaimToken()).isNull();
        assertThat(upload.getLeaseUntil()).isNull();
    }

    @Test
    void failedUploadReadReturnsTicketToPendingWithoutKeepingClaim() {
        upload.setSourceKey("synthetic-pending");
        upload.setContentType("image/png");
        upload.setFileSize(10);
        when(storage.readUpload(anyString(), eq("image/png"), eq(10L)))
                .thenThrow(RestorationException.unavailable());

        assertError("RESTORATION_UNAVAILABLE", () -> service.finalizeUpload(2L, 4L, 0));

        assertThat(upload.getStatus()).isEqualTo(RestorationUploadStatus.PENDING);
        assertThat(upload.getClaimToken()).isNull();
        assertThat(upload.getLeaseUntil()).isNull();
        verifyNoInteractions(media);
    }

    private byte[] png() throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB), "png", output);
        return output.toByteArray();
    }

    @ParameterizedTest
    @ValueSource(strings = {"clan", "uploader", "missing"})
    void uploadMetadataCannotBeReadOutsideItsOwnClanAndUploader(String wrong) {
        switch (wrong) {
            case "clan" -> upload.setClanId(99L);
            case "uploader" -> upload.setUploaderId(99L);
            case "missing" -> when(uploads.findById(4L)).thenReturn(Optional.empty());
            default -> throw new IllegalArgumentException(wrong);
        }
        assertError("RESTORATION_NOT_FOUND", () -> service.uploadStatus(2L, 4L));
        verifyNoInteractions(storage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"clan", "requester", "missing"})
    void requestsCannotBeReadOutsideTheirOriginalRequesterScope(String wrong) {
        switch (wrong) {
            case "clan" -> request.setClanId(99L);
            case "requester" -> request.setRequester(User.builder().id(99L).build());
            case "missing" -> when(requests.findById(1L)).thenReturn(Optional.empty());
            default -> throw new IllegalArgumentException(wrong);
        }
        assertError("RESTORATION_NOT_FOUND", () -> service.detail(2L, 1L));
        verifyNoInteractions(storage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"status", "version"})
    void creationRequiresTheExactVerifiedSourceRevision(String wrong) {
        if (wrong.equals("version")) {
            upload.setStatus(RestorationUploadStatus.VERIFIED);
            upload.setVersion(1L);
        }
        assertError("RESTORATION_SOURCE_VERSION", () -> service.create(2L,
                new RestorationCreateRequest(4, 0, RestorationMode.RESTORE), "synthetic-key"));
        verifyNoInteractions(storage, providers, quota, policy);
    }

    @Test
    void idempotentCreateReplaysOnlyTheSameUploadRevisionAndMode() {
        String payload = "4:0:synthetic-checksum:RESTORE:V1";
        request.setRequestDigest(com.company.project.module.restoration.support.RestorationImages.checksum(
                payload.getBytes(StandardCharsets.UTF_8)));
        when(requests.findByClanIdAndRequesterIdAndIdempotencyKey(2L, 3L, "synthetic-key"))
                .thenReturn(Optional.of(request));
        assertThat(service.create(2L, new RestorationCreateRequest(4, 0, RestorationMode.RESTORE),
                "synthetic-key").requestId()).isEqualTo(1L);
        request.setRequestDigest("different-digest");
        assertError("RESTORATION_IDEMPOTENCY", () -> service.create(2L,
                new RestorationCreateRequest(4, 0, RestorationMode.RESTORE), "synthetic-key"));
        verifyNoInteractions(storage, providers, quota);
    }

    @Test
    void admissionRespectsFeatureSwitchAndAvailableCredits() {
        upload.setStatus(RestorationUploadStatus.VERIFIED);
        var input = new RestorationCreateRequest(4, 0, RestorationMode.RESTORE);
        var settings = new SubscriptionSettings();
        when(policy.current()).thenReturn(settings);
        assertError("RESTORATION_UNAVAILABLE", () -> service.create(2L, input, "synthetic-key"));
        settings.setRetroRequestsEnabled(true);
        when(providers.current()).thenReturn(new RestorationProviderConfig("GEMINI", "synthetic-model", "V1", "V1"));
        when(quota.read(2L, null)).thenReturn(new RestorationUsageResponse(null, 1, 1, 0, 0, null, null));
        assertError("RESTORATION_QUOTA_EXCEEDED", () -> service.create(2L, input, "synthetic-key"));
        verify(requests, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @EnumSource(value = RestorationStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "PENDING")
    void cancellationCannotReleaseQuotaAfterDispatchOrTerminalState(RestorationStatus status) {
        request.setStatus(status);
        assertError("RESTORATION_STATE", () -> service.cancel(2L, 1L, 0));
        assertThat(request.getStatus()).isEqualTo(status);
        assertThat(request.getQuotaState()).isEqualTo(RestorationQuotaState.RESERVED);
        verifyNoInteractions(journal);
    }

    @Test
    void staleCancellationDoesNotReleaseQuota() {
        assertError("RESTORATION_VERSION", () -> service.cancel(2L, 1L, 1));
        assertThat(request.getStatus()).isEqualTo(RestorationStatus.PENDING);
        verifyNoInteractions(journal);
    }

    @ParameterizedTest
    @MethodSource("nonRetryableStates")
    void retryRequiresACompletedChargeOrAFailedReleasedReservation(RestorationStatus status, RestorationQuotaState state) {
        request.setStatus(status);
        request.setQuotaState(state);
        assertError("RESTORATION_RETRY_STATE", () -> service.retry(2L, 1L, "synthetic-key"));
        verifyNoInteractions(uploads, storage, providers, quota);
    }

    static Stream<Arguments> nonRetryableStates() {
        var retryable = Map.of(RestorationStatus.FAILED, RestorationQuotaState.RELEASED,
                RestorationStatus.DONE, RestorationQuotaState.CONSUMED);
        return Stream.of(RestorationStatus.values()).flatMap(status -> Stream.of(RestorationQuotaState.values())
                .filter(state -> state != retryable.get(status)).map(state -> Arguments.of(status, state)));
    }

    @ParameterizedTest
    @EnumSource(value = RestorationStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "DONE")
    void outputCannotBeDownloadedBeforeSuccessfulCompletion(RestorationStatus status) {
        request.setStatus(status);
        assertError("RESTORATION_RESULT_NOT_READY", () -> service.download(2L, 1L, false));
        verifyNoInteractions(storage);
    }

    @Test
    void changedObjectBindingAfterSigningPreventsTheOldUrlFromEscaping() {
        request.setStatus(RestorationStatus.DONE);
        request.setResultKey("synthetic-old-result");
        when(storage.download("synthetic-old-result")).thenAnswer(call -> {
            request.setResultKey("synthetic-new-result");
            return new PrivateMediaFileResponse("https://synthetic.invalid/private", "GET", Instant.now().plusSeconds(60), Map.of());
        });
        assertError("RESTORATION_NOT_FOUND", () -> service.download(2L, 1L, false));
        verify(storage).download("synthetic-old-result");
    }

    @Test
    void pendingJobCanBeCancelledBeforeDispatchAndReleasesItsReservation() {
        var result = service.cancel(2L, 1L, 0);
        assertThat(result.status()).isEqualTo(RestorationStatus.CANCELLED);
        assertThat(request.getQuotaState()).isEqualTo(RestorationQuotaState.RELEASED);
        assertThat(request.getCompletedAt()).isNotNull();
        verify(journal).append(request, 3L, "CANCELLED_BEFORE_DISPATCH");
    }

    @Test
    void originalDownloadIsAllowedWhileResultIsStillPending() {
        upload.setSealedKey("synthetic-sealed");
        var file = new PrivateMediaFileResponse("https://synthetic.invalid/source", "GET",
                Instant.now().plusSeconds(60), Map.of());
        when(storage.download("synthetic-sealed")).thenReturn(file);
        assertThat(service.download(2L, 1L, true)).isSameAs(file);
        verify(storage).download("synthetic-sealed");
    }

    @Test
    void adminUsageRequiresAnExistingClanBeforeReadingQuota() {
        assertError("RESTORATION_NOT_FOUND", () -> service.adminUsage(2L, null));
        verifyNoInteractions(quota);

        when(em.find(Clan.class, 2L, LockModeType.PESSIMISTIC_READ))
                .thenReturn(Clan.builder().id(2L).build());
        var usage = new RestorationUsageResponse(null, 3, 0, 0, 3, null, null);
        when(quota.read(2L, null)).thenReturn(usage);
        assertThat(service.adminUsage(2L, null)).isSameAs(usage);
    }

    @ParameterizedTest
    @CsvSource(value = {"0,NULL,false", "-1,NULL,false", "NULL,0,false", "NULL,-1,false", "NULL,NULL,true"}, nullValues = "NULL")
    void adminFilteringRejectsInvalidScopesAndReversedTimeRange(Long clan, Long period, boolean reversed) {
        Instant start = Instant.parse("2026-12-01T00:00:00Z");
        assertError("RESTORATION_INVALID_REQUEST", () -> service.adminList(clan, period, null, null,
                reversed ? start : null, reversed ? start.minusSeconds(1) : null, 0, 20));
        verify(admin).require();
    }

    @Test
    @SuppressWarnings("unchecked")
    void adminListAcceptsCombinedScopedFiltersAndEmptyResults() {
        when(requests.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(Page.empty());
        Instant from = Instant.parse("2026-01-01T00:00:00Z");
        Instant to = from.plusSeconds(3600);

        assertThat(service.adminList(2L, 4L, RestorationStatus.PENDING,
                RestorationQuotaState.RESERVED, from, to, 0, 20)).isNotNull();
        assertThat(service.adminList(null, null, null, null, null, null, 0, 20)).isNotNull();
        assertThat(service.list(2L, RestorationStatus.PENDING, 0, 20)).isNotNull();
    }

    private void assertError(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(RestorationException.class)
                .satisfies(error -> assertThat(((RestorationException) error).getErrorCode()).isEqualTo(code));
    }
}
