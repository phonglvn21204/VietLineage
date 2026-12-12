package com.company.project.module.restoration.service.impl;

import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.restoration.entity.RestorationRequest;
import com.company.project.module.restoration.entity.RestorationUpload;
import com.company.project.module.restoration.enums.RestorationMode;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.restoration.exception.RestorationException;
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
import java.time.Instant;
import java.util.Optional;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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

    private void preparationFailure(String reason) {
        when(storage.read("synthetic-source")).thenReturn(reason.equals("absent-source") ? Optional.empty()
                : Optional.of(reason.equals("checksum") ? new byte[]{1} : input));
        if (reason.equals("provider")) {
            when(providers.provider(any())).thenThrow(RestorationException.unavailable());
        }
    }
}
