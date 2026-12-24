package com.company.project.module.restoration.service.impl;

import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.restoration.entity.RestorationRequest;
import com.company.project.module.restoration.entity.RestorationUpload;
import com.company.project.module.restoration.enums.RestorationMode;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.exception.RestorationProviderException;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.restoration.repository.RestorationUploadRepository;
import com.company.project.module.restoration.service.ImageRestorationProvider;
import com.company.project.module.restoration.service.RestorationStorage;
import com.company.project.module.restoration.support.RestorationAccess;
import com.company.project.module.restoration.support.RestorationImages;
import com.company.project.module.restoration.support.RestorationJournal;
import com.company.project.module.restoration.support.RestorationProviders;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.nio.charset.StandardCharsets;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.argThat;

/** State-machine unit oracles using synchronous transaction callbacks, not a database race proof. */
class RestorationWorkerBoundaryTest {
    private final RestorationRequestRepository requests = mock(RestorationRequestRepository.class);
    private final RestorationUploadRepository uploads = mock(RestorationUploadRepository.class);
    private final MediaAssetRepository media = mock(MediaAssetRepository.class);
    private final RestorationAccess access = mock(RestorationAccess.class);
    private final RestorationProviders providers = mock(RestorationProviders.class);
    private final RestorationStorage storage = mock(RestorationStorage.class);
    private final RestorationJournal journal = mock(RestorationJournal.class);
    private final EntityManager em = mock(EntityManager.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final ImageRestorationProvider provider = mock(ImageRestorationProvider.class);
    private final RestorationProcessingServiceImpl worker = new RestorationProcessingServiceImpl(requests, uploads,
            media, access, providers, storage, journal, em, manager);
    private final byte[] input = "synthetic input".getBytes(StandardCharsets.UTF_8);
    private RestorationRequest row;

    @BeforeEach
    void setup() {
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        row = RestorationRequest.builder().id(1L).clanId(2L).requester(User.builder().id(3L).build())
                .sourceUploadId(4L).status(RestorationStatus.PENDING).quotaState(RestorationQuotaState.RESERVED)
                .mode(RestorationMode.RESTORE).providerCode("GEMINI").model("synthetic-model")
                .promptVersion("V1").adapterConfigRevision("V1").build();
        when(requests.findById(1L)).thenReturn(Optional.of(row));
        var source = new RestorationUpload();
        source.setNormalizedKey("synthetic-source");
        source.setChecksum(RestorationImages.checksum(input));
        when(uploads.findById(4L)).thenReturn(Optional.of(source));
        when(providers.provider(any())).thenReturn(provider);
    }

    @AfterEach
    void clearTransactionFlag() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @ParameterizedTest
    @EnumSource(value = RestorationStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "PENDING")
    void processNeverDispatchesAnAlreadyClaimedOrTerminalJob(RestorationStatus status) {
        row.setStatus(status);
        worker.process(1L);
        assertThat(row.getStatus()).isEqualTo(status);
        assertThat(row.getAttemptCount()).isZero();
        verifyNoInteractions(storage, providers, media, journal);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "legacy", "lease", "retry", "changed-status"})
    void unavailableJobsAndUnexpiredLeasesRemainUntouched(String guard) {
        switch (guard) {
            case "missing" -> when(requests.findById(1L)).thenReturn(Optional.empty());
            case "legacy" -> row.setClanId(null);
            case "lease" -> row.setLeaseUntil(Instant.now().plusSeconds(60));
            case "retry" -> row.setNextAttemptAt(Instant.now().plusSeconds(60));
            case "changed-status" -> doAnswer(call -> {
                row.setStatus(RestorationStatus.CANCELLED);
                return null;
            }).when(em).refresh(row, LockModeType.PESSIMISTIC_WRITE);
            default -> throw new IllegalArgumentException(guard);
        }
        worker.process(1L);
        assertThat(row.getAttemptCount()).isZero();
        verifyNoInteractions(storage, providers, media, journal);
    }

    @Test
    void anotherInFlightClanJobDefersTheClaimWithoutConsumingAnAttempt() {
        when(requests.existsByClanIdAndStatusInAndQuotaState(eq(2L), any(), eq(RestorationQuotaState.RESERVED)))
                .thenReturn(true);
        Instant before = Instant.now();
        worker.process(1L);
        assertThat(row.getStatus()).isEqualTo(RestorationStatus.PENDING);
        assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RESERVED);
        assertThat(row.getAttemptCount()).isZero();
        assertThat(row.getNextAttemptAt()).isBetween(before.plusSeconds(29), Instant.now().plusSeconds(31));
        verifyNoInteractions(storage, providers, media);
    }

    @ParameterizedTest
    @ValueSource(strings = {"authority", "attempts"})
    void unclaimableJobsReleaseReservedQuotaExactlyOnce(String reason) {
        if (reason.equals("authority")) {
            doThrow(RestorationException.missing()).when(access).member(3L, 2L);
        } else {
            row.setAttemptCount(3);
        }
        worker.process(1L);
        assertThat(row.getStatus()).isEqualTo(RestorationStatus.FAILED);
        assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RELEASED);
        assertThat(row.getCompletedAt()).isNotNull();
        assertThat(row.getFailureCode()).isEqualTo(reason.equals("authority") ? "MEMBER_ACCESS_CHANGED" : "PREPARATION_EXHAUSTED");
        verify(journal).append(row, null, "FAILED");
        verifyNoInteractions(storage, providers, media);
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent-source", "checksum", "provider"})
    void preparationFailureSchedulesRetryAndDoesNotConsumeQuota(String cause) {
        preparationFailure(cause);
        worker.process(1L);
        assertThat(row.getStatus()).isEqualTo(RestorationStatus.PENDING);
        assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RESERVED);
        assertThat(row.getAttemptCount()).isEqualTo(1);
        assertThat(row.getLeaseUntil()).isNull();
        assertThat(row.getNextAttemptAt()).isAfter(Instant.now().plusSeconds(20));
        verifyNoInteractions(media);
        verify(provider, never()).restore(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent-source", "checksum", "provider"})
    void finalPreparationFailureReleasesQuotaInsteadOfRetryingForever(String cause) {
        row.setAttemptCount(2);
        preparationFailure(cause);
        worker.process(1L);
        assertThat(row.getAttemptCount()).isEqualTo(3);
        assertThat(row.getStatus()).isEqualTo(RestorationStatus.FAILED);
        assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RELEASED);
        assertThat(row.getFailureCode()).isEqualTo("PREPARATION_EXHAUSTED");
        verifyNoInteractions(media);
    }

    @ParameterizedTest
    @ValueSource(strings = {"status", "token", "missing-lease", "expired-lease", "peer"})
    void recheckingAfterStorageReadCannotDispatchAChangedClaim(String changed) {
        when(requests.existsByClanIdAndStatusInAndQuotaState(eq(2L), any(), eq(RestorationQuotaState.RESERVED)))
                .thenReturn(false, changed.equals("peer"));
        when(storage.read("synthetic-source")).thenAnswer(call -> {
            switch (changed) {
                case "status" -> row.setStatus(RestorationStatus.CANCELLED);
                case "token" -> row.setDispatchToken("different-claim");
                case "missing-lease" -> row.setLeaseUntil(null);
                case "expired-lease" -> row.setLeaseUntil(Instant.now().minusSeconds(1));
                case "peer" -> { }
                default -> throw new IllegalArgumentException(changed);
            }
            return Optional.of(input);
        });
        worker.process(1L);
        assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RESERVED);
        assertThat(row.getStatus()).isNotEqualTo(RestorationStatus.PROCESSING);
        verify(provider, never()).restore(any(), any(), any());
        verifyNoInteractions(media);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "legacy", "not-in-flight", "not-dispatched", "recent", "retry", "changed-status"})
    void reconcileOnlyLooksUpOldDueInFlightJobs(String reason) {
        row.setStatus(RestorationStatus.UNKNOWN);
        row.setDispatchedAt(Instant.now().minusSeconds(181));
        switch (reason) {
            case "missing" -> when(requests.findById(1L)).thenReturn(Optional.empty());
            case "legacy" -> row.setClanId(null);
            case "not-in-flight" -> row.setStatus(RestorationStatus.DONE);
            case "not-dispatched" -> row.setDispatchedAt(null);
            case "recent" -> row.setDispatchedAt(Instant.now().minusSeconds(60));
            case "retry" -> row.setNextAttemptAt(Instant.now().plusSeconds(60));
            case "changed-status" -> doAnswer(call -> {
                row.setStatus(RestorationStatus.DONE);
                return null;
            }).when(em).refresh(row, LockModeType.PESSIMISTIC_WRITE);
            default -> throw new IllegalArgumentException(reason);
        }
        worker.reconcile(1L);
        verifyNoInteractions(storage, providers, media, journal);
    }

    @Test
    void workerRejectsExecutionInsideACallersTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        assertThatThrownBy(() -> worker.process(1L)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> worker.reconcile(1L)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(requests, storage, providers);
    }

    @Test
    void schedulerReconcilesOldJobsBeforeClaimingPendingJobs() {
        when(requests.unsettled(any(), any(), any(), any())).thenReturn(List.of(1L));
        when(requests.pending(eq(RestorationStatus.PENDING), any(), any())).thenReturn(List.of(2L));
        when(requests.findById(2L)).thenReturn(Optional.empty());

        worker.tick();

        verify(requests).findById(1L);
        verify(requests).findById(2L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"definitive", "ambiguous", "runtime", "invalid-image"})
    void providerOutcomeDeterminesWhetherQuotaIsReleasedOrHeld(String outcome) {
        when(storage.read("synthetic-source")).thenReturn(Optional.of(input));
        switch (outcome) {
            case "definitive" -> when(provider.restore(any(), any(), any()))
                    .thenThrow(new RestorationProviderException("PROVIDER_REJECTED", true));
            case "ambiguous" -> when(provider.restore(any(), any(), any()))
                    .thenThrow(new RestorationProviderException("PROVIDER_TIMEOUT", false));
            case "runtime" -> when(provider.restore(any(), any(), any()))
                    .thenThrow(new IllegalStateException("connection lost"));
            case "invalid-image" -> when(provider.restore(any(), any(), any())).thenReturn(new byte[]{1, 2, 3});
            default -> throw new IllegalArgumentException(outcome);
        }

        worker.process(1L);

        if (outcome.equals("ambiguous") || outcome.equals("runtime")) {
            assertThat(row.getStatus()).isEqualTo(RestorationStatus.UNKNOWN);
            assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RESERVED);
            assertThat(row.getFailureCode()).isEqualTo(outcome.equals("ambiguous")
                    ? "PROVIDER_TIMEOUT" : "PROVIDER_OUTCOME_UNKNOWN");
            verify(journal).append(row, null, "OUTCOME_UNKNOWN");
        } else {
            assertThat(row.getStatus()).isEqualTo(RestorationStatus.FAILED);
            assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RELEASED);
            assertThat(row.getFailureCode()).isEqualTo(outcome.equals("definitive")
                    ? "PROVIDER_REJECTED" : "PROVIDER_INVALID_IMAGE");
            verify(journal).append(row, null, "FAILED");
        }
        verifyNoInteractions(media);
    }

    @Test
    void validProviderImageCompletesAndConsumesExactlyOneReservation() throws Exception {
        byte[] png = png();
        when(storage.read("synthetic-source")).thenReturn(Optional.of(input));
        when(provider.restore(any(), any(), any())).thenReturn(png);
        when(media.saveAndFlush(any())).thenReturn(MediaAsset.builder().id(6L).build());

        worker.process(1L);

        assertThat(row.getStatus()).isEqualTo(RestorationStatus.DONE);
        assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.CONSUMED);
        assertThat(row.getRestoredMedia().getId()).isEqualTo(6L);
        assertThat(row.getCompletedAt()).isNotNull();
        verify(journal).append(row, null, "COMPLETED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"jpeg", "webp"})
    void providerImageKeepsOriginalBytesAndMime(String format) throws Exception {
        byte[] image = format.equals("jpeg") ? jpeg()
                : new byte[]{'R', 'I', 'F', 'F', 8, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};
        String mime = "image/" + format;
        when(storage.read("synthetic-source")).thenReturn(Optional.of(input));
        when(provider.restore(any(), any(), any())).thenReturn(image);
        when(media.saveAndFlush(any())).thenReturn(MediaAsset.builder().id(6L).build());

        worker.process(1L);

        assertThat(row.getStatus()).isEqualTo(RestorationStatus.DONE);
        verify(storage).write(any(), eq(image), eq(mime));
        verify(media).saveAndFlush(argThat(asset -> mime.equals(asset.getMimeType())));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void explicit503UsesDurableRetryBudgetAndJitteredDelay(int previousRetries) {
        when(storage.read("synthetic-source")).thenReturn(Optional.of(input));
        when(provider.restore(any(), any(), any()))
                .thenThrow(new RestorationProviderException("PROVIDER_HTTP_503", false));
        when(journal.count(1L, "PROVIDER_503_RETRY")).thenReturn((long) previousRetries);
        Instant before = Instant.now();

        worker.process(1L);

        if (previousRetries == 3) {
            assertThat(row.getStatus()).isEqualTo(RestorationStatus.FAILED);
            assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RELEASED);
            assertThat(row.getFailureCode()).isEqualTo("PROVIDER_503_RETRIES_EXHAUSTED");
            verify(journal).append(row, null, "FAILED");
        } else {
            long delay = new long[]{2_000, 5_000, 10_000}[previousRetries];
            assertThat(row.getNextAttemptAt()).isBetween(before.plusMillis(delay),
                    Instant.now().plusMillis(delay + 1_000));
            assertThat(row.getStatus()).isEqualTo(RestorationStatus.PENDING);
            assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RESERVED);
            assertThat(row.getFailureCode()).isEqualTo("PROVIDER_HTTP_503");
            assertThat(row.getDispatchToken()).isNull();
            assertThat(row.getDispatchedAt()).isNull();
            assertThat(row.getResultKey()).isNull();
            assertThat(row.getAttemptCount()).isZero();
            verify(journal).append(row, null, "PROVIDER_503_RETRY");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROVIDER_HTTP_500", "PROVIDER_OUTCOME_UNKNOWN", "PROVIDER_HTTP_504"})
    void ambiguousFailuresAreNeverAutomaticallyRetriedOrRefunded(String code) {
        when(storage.read("synthetic-source")).thenReturn(Optional.of(input));
        when(provider.restore(any(), any(), any())).thenThrow(new RestorationProviderException(code, false));
        worker.process(1L);
        assertThat(row.getStatus()).isEqualTo(RestorationStatus.UNKNOWN);
        assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RESERVED);
        verify(journal, never()).count(any(), any());
    }

    @Test
    void stale503ResponseCannotRequeueAChangedDispatch() {
        when(storage.read("synthetic-source")).thenReturn(Optional.of(input));
        when(provider.restore(any(), any(), any())).thenAnswer(call -> {
            row.setDispatchToken("newer-dispatch-token");
            throw new RestorationProviderException("PROVIDER_HTTP_503", false);
        });
        worker.process(1L);
        assertThat(row.getStatus()).isEqualTo(RestorationStatus.PROCESSING);
        assertThat(row.getDispatchToken()).isEqualTo("newer-dispatch-token");
        verify(journal, never()).count(any(), any());
    }

    @Test
    void reconciliationRechecksDispatchAgeAfterAcquiringTheLock() {
        row.setStatus(RestorationStatus.UNKNOWN);
        row.setFailureCode("PROVIDER_HTTP_503");
        row.setDispatchedAt(Instant.now().minusSeconds(240));
        doAnswer(call -> {
            row.setStatus(RestorationStatus.PROCESSING);
            row.setDispatchedAt(Instant.now());
            return null;
        }).when(em).refresh(row, LockModeType.PESSIMISTIC_WRITE);
        worker.reconcile(1L);
        assertThat(row.getStatus()).isEqualTo(RestorationStatus.PROCESSING);
        verifyNoInteractions(storage, providers, journal);
    }

    @Test
    void uncertainResultWriteKeepsReservationForReconciliation() throws Exception {
        when(storage.read("synthetic-source")).thenReturn(Optional.of(input));
        when(provider.restore(any(), any(), any())).thenReturn(png());
        doThrow(new IllegalStateException("write timeout")).when(storage).write(any(), any(), any());

        worker.process(1L);

        assertThat(row.getStatus()).isEqualTo(RestorationStatus.UNKNOWN);
        assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RESERVED);
        assertThat(row.getFailureCode()).isEqualTo("RESULT_SAVE_UNKNOWN");
        verifyNoInteractions(media);
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "missing-checksum", "wrong-checksum", "read-error", "invalid-image"})
    void oldResultWithoutVerifiedBytesRemainsReservedForManualRecovery(String scenario) throws Exception {
        byte[] png = png();
        row.setStatus(RestorationStatus.SAVING);
        row.setDispatchedAt(Instant.now().minusSeconds(200));
        row.setDispatchToken("token");
        row.setResultKey("synthetic-result");
        row.setResultChecksum(RestorationImages.checksum(png));
        switch (scenario) {
            case "absent" -> when(storage.read("synthetic-result")).thenReturn(Optional.empty());
            case "missing-checksum" -> {
                row.setResultChecksum(null);
                when(storage.read("synthetic-result")).thenReturn(Optional.of(png));
            }
            case "wrong-checksum" -> when(storage.read("synthetic-result")).thenReturn(Optional.of(new byte[]{1}));
            case "read-error" -> when(storage.read("synthetic-result")).thenThrow(new IllegalStateException("unavailable"));
            case "invalid-image" -> {
                byte[] invalid = new byte[]{1, 2, 3};
                row.setResultChecksum(RestorationImages.checksum(invalid));
                when(storage.read("synthetic-result")).thenReturn(Optional.of(invalid));
            }
            default -> throw new IllegalArgumentException(scenario);
        }

        worker.reconcile(1L);

        assertThat(row.getStatus()).isEqualTo(RestorationStatus.UNKNOWN);
        assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RESERVED);
        assertThat(row.getFailureCode()).isEqualTo(scenario.equals("read-error") || scenario.equals("invalid-image")
                ? "RESULT_LOOKUP_UNAVAILABLE" : "DISPATCH_OUTCOME_UNKNOWN");
        verifyNoInteractions(media);
    }

    @Test
    void oldVerifiedResultCanCompleteWithoutCallingProviderAgain() throws Exception {
        byte[] png = png();
        row.setStatus(RestorationStatus.SAVING);
        row.setDispatchedAt(Instant.now().minusSeconds(200));
        row.setDispatchToken("token");
        row.setResultKey("synthetic-result");
        row.setResultChecksum(RestorationImages.checksum(png));
        when(storage.read("synthetic-result")).thenReturn(Optional.of(png));
        when(media.saveAndFlush(any())).thenReturn(MediaAsset.builder().id(6L).build());

        worker.reconcile(1L);

        assertThat(row.getStatus()).isEqualTo(RestorationStatus.DONE);
        assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.CONSUMED);
        verifyNoInteractions(providers);
    }

    @Test
    void storedWebpResultCanCompleteAfterWorkerRestart() {
        byte[] webp = new byte[]{'R', 'I', 'F', 'F', 8, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};
        row.setStatus(RestorationStatus.SAVING);
        row.setDispatchedAt(Instant.now().minusSeconds(200));
        row.setDispatchToken("token");
        row.setResultKey("synthetic-result");
        row.setResultChecksum(RestorationImages.checksum(webp));
        when(storage.read("synthetic-result")).thenReturn(Optional.of(webp));
        when(media.saveAndFlush(any())).thenReturn(MediaAsset.builder().id(6L).build());

        worker.reconcile(1L);

        assertThat(row.getStatus()).isEqualTo(RestorationStatus.DONE);
        verify(media).saveAndFlush(argThat(asset -> "image/webp".equals(asset.getMimeType())));
        verifyNoInteractions(providers);
    }

    @Test
    void repeatedUnknownReconciliationDoesNotAppendDuplicateOutcomeJournal() {
        row.setStatus(RestorationStatus.UNKNOWN);
        row.setDispatchedAt(Instant.now().minusSeconds(200));
        row.setDispatchToken("token");
        row.setResultKey("synthetic-result");
        row.setFailureCode("PREVIOUS_UNKNOWN");
        when(storage.read("synthetic-result")).thenReturn(Optional.empty());

        worker.reconcile(1L);
        assertThat(row.getFailureCode()).isEqualTo("PREVIOUS_UNKNOWN");
        row.setNextAttemptAt(null);
        worker.reconcile(1L);

        verify(journal, times(0)).append(row, null, "OUTCOME_UNKNOWN");
        assertThat(row.getQuotaState()).isEqualTo(RestorationQuotaState.RESERVED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"token", "quota", "status"})
    void resultRecoveryCannotCompleteAJobChangedAfterObjectRead(String changed) throws Exception {
        byte[] png = png();
        row.setStatus(RestorationStatus.SAVING);
        row.setDispatchedAt(Instant.now().minusSeconds(200));
        row.setDispatchToken("token");
        row.setResultKey("synthetic-result");
        row.setResultChecksum(RestorationImages.checksum(png));
        when(storage.read("synthetic-result")).thenAnswer(call -> {
            switch (changed) {
                case "token" -> row.setDispatchToken("different-token");
                case "quota" -> row.setQuotaState(RestorationQuotaState.RELEASED);
                case "status" -> row.setStatus(RestorationStatus.DONE);
                default -> throw new IllegalArgumentException(changed);
            }
            return Optional.of(png);
        });

        worker.reconcile(1L);

        verifyNoInteractions(media);
        assertThat(row.getRestoredMedia()).isNull();
    }

    private byte[] png() throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB), "png", output);
        return output.toByteArray();
    }

    private byte[] jpeg() throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpeg", output);
        return output.toByteArray();
    }

    private void preparationFailure(String reason) {
        when(storage.read("synthetic-source")).thenReturn(reason.equals("absent-source") ? Optional.empty()
                : Optional.of(reason.equals("checksum") ? new byte[]{1} : input));
        if (reason.equals("provider")) {
            when(providers.provider(any())).thenThrow(RestorationException.unavailable());
        }
    }
}
