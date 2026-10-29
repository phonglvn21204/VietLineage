package com.company.project.module.restoration.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.restoration.entity.RestorationRequest;
import com.company.project.module.restoration.enums.RestorationMode;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.exception.RestorationProviderException;
import com.company.project.module.restoration.model.RestorationProviderConfig;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.restoration.repository.RestorationUploadRepository;
import com.company.project.module.restoration.service.RestorationProcessingService;
import com.company.project.module.restoration.service.RestorationStorage;
import com.company.project.module.restoration.support.RestorationAccess;
import com.company.project.module.restoration.support.RestorationImages;
import com.company.project.module.restoration.support.RestorationJournal;
import com.company.project.module.restoration.support.RestorationProviders;
import com.company.project.module.restoration.validator.RestorationInput;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RestorationProcessingServiceImpl implements RestorationProcessingService {
    private final RestorationRequestRepository requests;
    private final RestorationUploadRepository uploads;
    private final MediaAssetRepository media;
    private final RestorationAccess access;
    private final RestorationProviders providers;
    private final RestorationStorage storage;
    private final RestorationJournal journal;
    private final EntityManager em;
    private final TransactionTemplate transactions;
    private final Semaphore concurrency = new Semaphore(2);
    private static final List<RestorationStatus> IN_FLIGHT = List.of(RestorationStatus.PROCESSING,
            RestorationStatus.SAVING, RestorationStatus.UNKNOWN);

    public RestorationProcessingServiceImpl(RestorationRequestRepository requests, RestorationUploadRepository uploads,
            MediaAssetRepository media, RestorationAccess access, RestorationProviders providers,
            RestorationStorage storage, RestorationJournal journal, EntityManager em, PlatformTransactionManager manager) {
        this.requests = requests;
        this.uploads = uploads;
        this.media = media;
        this.access = access;
        this.providers = providers;
        this.storage = storage;
        this.journal = journal;
        this.em = em;
        this.transactions = new TransactionTemplate(manager);
    }

    @Override
    public void tick() {
        for (Long id : requests.unsettled(IN_FLIGHT, Instant.now().minusSeconds(180), Instant.now(), PageRequest.of(0, 10))) {
            reconcile(id);
        }
        for (Long id : requests.pending(RestorationStatus.PENDING, Instant.now(), PageRequest.of(0, 10))) {
            process(id);
        }
    }

    @Override
    public void process(Long id) {
        noTransaction();
        if (!concurrency.tryAcquire()) {
            return;
        }
        try {
            Work work = tx(() -> claim(id));
            if (work == null) {
                return;
            }
            byte[] input;
            try {
                input = storage.read(work.sourceKey()).orElseThrow(RestorationException::missing);
                if (!work.sourceChecksum().equals(RestorationImages.checksum(input))) {
                    throw RestorationException.invalid();
                }
                providers.provider(work.config());
            } catch (RuntimeException ex) {
                preparationFailed(work);
                return;
            }
            if (!Boolean.TRUE.equals(tx(() -> dispatch(work)))) {
                return;
            }
            byte[] output;
            try {
                output = providers.provider(work.config()).restore(input, work.mode(), work.config());
            } catch (RestorationProviderException ex) {
                fail(work, ex.definitive(), ex.code());
                return;
            } catch (RuntimeException ex) {
                fail(work, false, "PROVIDER_OUTCOME_UNKNOWN");
                return;
            }
            try {
                output = RestorationImages.normalize(output, "image/png", RestorationInput.OUTPUT_BYTES);
            } catch (RuntimeException ex) {
                fail(work, true, "PROVIDER_INVALID_IMAGE");
                return;
            }
            String checksum = RestorationImages.checksum(output);
            try {
                tx(() -> {
                    var row = settleRow(work);
                    if (row != null) {
                        row.setStatus(RestorationStatus.SAVING);
                        row.setResultChecksum(checksum);
                        journal.append(row, null, "SAVING");
                    }
                    return true;
                });
                storage.write(work.resultKey(), output, "image/png");
                complete(work, checksum, output.length);
            } catch (RuntimeException ex) {
                fail(work, false, "RESULT_SAVE_UNKNOWN");
            }
        } finally {
            concurrency.release();
        }
    }

    @Override
    public void reconcile(Long id) {
        noTransaction();
        Work work = tx(() -> {
            var row = requests.findById(id).orElse(null);
            if (row == null || row.getClanId() == null || !IN_FLIGHT.contains(row.getStatus())
                    || row.getDispatchedAt() == null || row.getDispatchedAt().isAfter(Instant.now().minusSeconds(180))) {
                return null;
            }
            em.find(Clan.class, row.getClanId(), LockModeType.PESSIMISTIC_WRITE);
            em.refresh(row, LockModeType.PESSIMISTIC_WRITE);
            if (!IN_FLIGHT.contains(row.getStatus())
                    || row.getNextAttemptAt() != null && row.getNextAttemptAt().isAfter(Instant.now())) {
                return null;
            }
            // Move checked jobs behind older unchecked jobs; one unresolved clan must not starve recovery.
            row.setNextAttemptAt(Instant.now().plusSeconds(60));
            return work(row);
        });
        if (work == null) {
            return;
        }
        try {
            var stored = storage.read(work.resultKey());
            if (stored.isPresent() && work.resultChecksum() != null
                    && work.resultChecksum().equals(RestorationImages.checksum(stored.get()))) {
                RestorationImages.normalize(stored.get(), "image/png", RestorationInput.OUTPUT_BYTES);
                complete(work, work.resultChecksum(), stored.get().length);
            } else {
                fail(work, false, "DISPATCH_OUTCOME_UNKNOWN");
            }
        } catch (RuntimeException ex) {
            fail(work, false, "RESULT_LOOKUP_UNAVAILABLE");
        }
    }

    private Work claim(Long id) {
        var row = requests.findById(id).orElse(null);
        if (row == null || row.getClanId() == null || row.getStatus() != RestorationStatus.PENDING) {
            return null;
        }
        boolean authorized = authorize(row);
        em.refresh(row, LockModeType.PESSIMISTIC_WRITE);
        if (row.getStatus() != RestorationStatus.PENDING
                || row.getLeaseUntil() != null && row.getLeaseUntil().isAfter(Instant.now())
                || row.getNextAttemptAt() != null && row.getNextAttemptAt().isAfter(Instant.now())) {
            return null;
        }
        if (!authorized) {
            release(row, "OWNER_ACCESS_CHANGED");
            return null;
        }
        if (requests.existsByClanIdAndStatusInAndQuotaState(row.getClanId(), IN_FLIGHT, RestorationQuotaState.RESERVED)) {
            row.setNextAttemptAt(Instant.now().plusSeconds(30));
            return null;
        }
        if (row.getAttemptCount() >= 3) {
            release(row, "PREPARATION_EXHAUSTED");
            return null;
        }
        row.setAttemptCount(row.getAttemptCount() + 1);
        row.setDispatchToken(UUID.randomUUID().toString());
        row.setLeaseUntil(Instant.now().plusSeconds(90));
        row.setResultKey("restoration/result/" + row.getClanId() + "/" + row.getDispatchToken());
        requests.flush();
        return work(row);
    }

    private boolean dispatch(Work work) {
        var row = requests.findById(work.id()).orElseThrow(RestorationException::missing);
        boolean authorized = authorize(row);
        em.refresh(row, LockModeType.PESSIMISTIC_WRITE);
        if (row.getStatus() != RestorationStatus.PENDING || !Objects.equals(row.getDispatchToken(), work.token())
                || row.getLeaseUntil() == null || !row.getLeaseUntil().isAfter(Instant.now())) {
            return false;
        }
        if (!authorized) {
            release(row, "OWNER_ACCESS_CHANGED");
            return false;
        }
        if (requests.existsByClanIdAndStatusInAndQuotaState(row.getClanId(), IN_FLIGHT, RestorationQuotaState.RESERVED)) {
            row.setLeaseUntil(null);
            row.setNextAttemptAt(Instant.now().plusSeconds(30));
            return false;
        }
        row.setStatus(RestorationStatus.PROCESSING);
        row.setDispatchedAt(Instant.now());
        row.setLeaseUntil(null);
        journal.append(row, null, "DISPATCHED");
        return true;
    }

    private boolean authorize(RestorationRequest row) {
        try {
            access.owner(row.getRequester().getId(), row.getClanId());
            return true;
        } catch (RestorationException ex) {
            // Access takes user then clan locks even on denial; settlement never takes user after clan.
            return false;
        }
    }

    private void preparationFailed(Work work) {
        tx(() -> {
            em.find(Clan.class, work.clanId(), LockModeType.PESSIMISTIC_WRITE);
            var row = requests.findById(work.id()).orElseThrow(RestorationException::missing);
            em.refresh(row, LockModeType.PESSIMISTIC_WRITE);
            if (row.getStatus() == RestorationStatus.PENDING && Objects.equals(row.getDispatchToken(), work.token())) {
                row.setLeaseUntil(null);
                if (row.getAttemptCount() >= 3) {
                    release(row, "PREPARATION_EXHAUSTED");
                } else {
                    row.setNextAttemptAt(Instant.now().plusSeconds(30L * row.getAttemptCount()));
                }
            }
            return true;
        });
    }

    private void fail(Work work, boolean definitive, String reason) {
        tx(() -> {
            var row = settleRow(work);
            if (row == null) {
                return true;
            }
            if (definitive && row.getStatus() == RestorationStatus.PROCESSING) {
                release(row, reason);
            } else if (row.getStatus() != RestorationStatus.UNKNOWN) {
                row.setStatus(RestorationStatus.UNKNOWN);
                row.setFailureCode(reason);
                journal.append(row, null, "OUTCOME_UNKNOWN");
            }
            return true;
        });
    }

    private void complete(Work work, String checksum, long size) {
        tx(() -> {
            var row = settleRow(work);
            if (row == null) {
                return true;
            }
            if (!checksum.equals(row.getResultChecksum())) {
                throw RestorationException.conflict("RESULT_CHECKSUM");
            }
            MediaAsset result = media.saveAndFlush(MediaAsset.builder().uploader(row.getRequester()).mediaType(MediaType.IMAGE)
                    .mimeType("image/png").fileSize(size).build());
            row.setRestoredMedia(result);
            row.setStatus(RestorationStatus.DONE);
            row.setQuotaState(RestorationQuotaState.CONSUMED);
            row.setCompletedAt(Instant.now());
            row.setFailureCode(null);
            journal.append(row, null, "COMPLETED");
            return true;
        });
    }

    private RestorationRequest settleRow(Work work) {
        em.find(Clan.class, work.clanId(), LockModeType.PESSIMISTIC_WRITE);
        var row = requests.findById(work.id()).orElseThrow(RestorationException::missing);
        em.refresh(row, LockModeType.PESSIMISTIC_WRITE);
        return Objects.equals(work.token(), row.getDispatchToken()) && row.getQuotaState() == RestorationQuotaState.RESERVED
                && IN_FLIGHT.contains(row.getStatus()) ? row : null;
    }

    private void release(RestorationRequest row, String reason) {
        row.setStatus(RestorationStatus.FAILED);
        row.setQuotaState(RestorationQuotaState.RELEASED);
        row.setCompletedAt(Instant.now());
        row.setFailureCode(reason);
        row.setLeaseUntil(null);
        journal.append(row, null, "FAILED");
    }

    private Work work(RestorationRequest row) {
        var source = uploads.findById(row.getSourceUploadId()).orElseThrow(RestorationException::missing);
        return new Work(row.getId(), row.getClanId(), row.getDispatchToken(), source.getNormalizedKey(),
                source.getChecksum(), row.getResultKey(), row.getResultChecksum(), row.getMode(),
                new RestorationProviderConfig(row.getProviderCode(), row.getModel(), row.getPromptVersion(),
                        row.getAdapterConfigRevision()));
    }

    private <T> T tx(Supplier<T> work) {
        return transactions.execute(status -> work.get());
    }

    private void noTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Restoration worker cannot run inside a transaction");
        }
    }

    private record Work(Long id, Long clanId, String token, String sourceKey, String sourceChecksum,
            String resultKey, String resultChecksum, RestorationMode mode, RestorationProviderConfig config) {
    }
}
