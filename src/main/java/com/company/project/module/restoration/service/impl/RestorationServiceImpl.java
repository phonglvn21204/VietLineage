package com.company.project.module.restoration.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.common.security.PlatformAdminAccess;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.restoration.dto.request.RestorationCreateRequest;
import com.company.project.module.restoration.dto.request.RestorationUploadRequest;
import com.company.project.module.restoration.dto.response.RestorationResponse;
import com.company.project.module.restoration.dto.response.RestorationUploadResponse;
import com.company.project.module.restoration.dto.response.RestorationUsageResponse;
import com.company.project.module.restoration.entity.RestorationRequest;
import com.company.project.module.restoration.entity.RestorationUpload;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.restoration.enums.RestorationUploadStatus;
import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.mapper.RestorationMapper;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.restoration.repository.RestorationUploadRepository;
import com.company.project.module.restoration.service.RestorationService;
import com.company.project.module.restoration.service.RestorationStorage;
import com.company.project.module.restoration.support.RestorationAccess;
import com.company.project.module.restoration.support.RestorationAlbumFiles;
import com.company.project.module.restoration.support.RestorationImages;
import com.company.project.module.restoration.support.RestorationJournal;
import com.company.project.module.restoration.support.RestorationProviders;
import com.company.project.module.restoration.support.RestorationQuotaReader;
import com.company.project.module.restoration.validator.RestorationInput;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.subscription.support.SubscriptionPolicy;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Slf4j
public class RestorationServiceImpl implements RestorationService {
    private final RestorationAccess access;
    private final PlatformAdminAccess admin;
    private final RestorationUploadRepository uploads;
    private final RestorationRequestRepository requests;
    private final MediaAssetRepository media;
    private final RestorationStorage storage;
    private final RestorationProviders providers;
    private final RestorationQuotaReader quota;
    private final SubscriptionPolicy policy;
    private final RestorationJournal journal;
    private final AuditLogService audit;
    private final EntityManager em;
    private final TransactionTemplate transactions;

    public RestorationServiceImpl(RestorationAccess access, PlatformAdminAccess admin, RestorationUploadRepository uploads,
            RestorationRequestRepository requests, MediaAssetRepository media, RestorationStorage storage,
            RestorationProviders providers, RestorationQuotaReader quota, SubscriptionPolicy policy,
            RestorationJournal journal, AuditLogService audit, EntityManager em, PlatformTransactionManager manager) {
        this.access = access;
        this.admin = admin;
        this.uploads = uploads;
        this.requests = requests;
        this.media = media;
        this.storage = storage;
        this.providers = providers;
        this.quota = quota;
        this.policy = policy;
        this.journal = journal;
        this.audit = audit;
        this.em = em;
        this.transactions = new TransactionTemplate(manager);
    }

    @Override
    public RestorationUploadResponse upload(Long clanId, RestorationUploadRequest input) {
        noTransaction();
        if (input == null || input.fileSize() < 1 || input.fileSize() > RestorationInput.INPUT_BYTES
                || !List.of("image/png", "image/jpeg").contains(input.contentType())) {
            throw RestorationException.invalid();
        }
        long caller = access.caller();
        var ticket = tx(() -> {
            access.member(caller, clanId);
            storage.requireReady();
            if (uploads.countByClanIdAndUploaderIdAndStatusInAndExpiresAtAfter(clanId, caller,
                    List.of(RestorationUploadStatus.PENDING, RestorationUploadStatus.VERIFYING), Instant.now()) >= 3) {
                throw new RestorationException("RESTORATION_UPLOAD_LIMIT", HttpStatus.TOO_MANY_REQUESTS);
            }
            RestorationUpload row = new RestorationUpload();
            row.setClanId(clanId);
            row.setUploaderId(caller);
            row.setStatus(RestorationUploadStatus.PENDING);
            row.setSourceKey(key("pending", clanId));
            row.setContentType(input.contentType());
            row.setFileSize(input.fileSize());
            row.setExpiresAt(Instant.now().plusSeconds(300));
            uploads.saveAndFlush(row);
            audit.append(new AuditEntry(caller, "RESTORATION_UPLOAD_CREATE", "RESTORATION_UPLOAD", row.getId(), Map.of()));
            log.info("Restoration upload admitted uploadId={} clanId={} contentType={} bytes={} expiresAt={}",
                    row.getId(), clanId, row.getContentType(), row.getFileSize(), row.getExpiresAt());
            return row;
        });
        var file = storage.upload(ticket.getSourceKey(), ticket.getContentType(), ticket.getFileSize());
        return tx(() -> {
            access.member(caller, clanId);
            return RestorationMapper.upload(uploadRow(clanId, ticket.getId(), caller), file);
        });
    }

    @Override
    public RestorationUploadResponse uploadStatus(Long clanId, Long uploadId) {
        return tx(() -> {
            long caller = access.caller();
            access.member(caller, clanId);
            return RestorationMapper.upload(uploadRow(clanId, uploadId, caller), null);
        });
    }

    @Override
    public RestorationUploadResponse finalizeUpload(Long clanId, Long uploadId, long version) {
        noTransaction();
        long caller = access.caller();
        RestorationUpload claim = tx(() -> {
            access.member(caller, clanId);
            var row = uploadRow(clanId, uploadId, caller);
            if (row.getStatus() == RestorationUploadStatus.VERIFIED) {
                return row;
            }
            if (row.getVersion() != version || !row.getExpiresAt().isAfter(Instant.now())
                    || row.getLeaseUntil() != null && row.getLeaseUntil().isAfter(Instant.now())) {
                throw RestorationException.conflict("UPLOAD_STATE");
            }
            row.setClaimToken(UUID.randomUUID().toString());
            row.setLeaseUntil(Instant.now().plusSeconds(90));
            row.setSealedKey(key("original", clanId));
            row.setNormalizedKey(key("source", clanId));
            row.setStatus(RestorationUploadStatus.VERIFYING);
            uploads.flush();
            return row;
        });
        if (claim.getStatus() == RestorationUploadStatus.VERIFIED) {
            return RestorationMapper.upload(claim, null);
        }
        try {
            byte[] original = storage.readUpload(claim.getSourceKey(), claim.getContentType(), claim.getFileSize());
            byte[] normalized = RestorationImages.normalize(original, claim.getContentType(), RestorationInput.INPUT_BYTES);
            storage.write(claim.getSealedKey(), original, claim.getContentType());
            storage.write(claim.getNormalizedKey(), normalized, "image/png");
            String checksum = RestorationImages.checksum(normalized);
            return tx(() -> {
                access.member(caller, clanId);
                var row = uploadRow(clanId, uploadId, caller);
                if (row.getStatus() != RestorationUploadStatus.VERIFYING
                        || !Objects.equals(row.getClaimToken(), claim.getClaimToken())) {
                    throw RestorationException.conflict("UPLOAD_STATE");
                }
                MediaAsset asset = media.saveAndFlush(MediaAsset.builder().uploader(em.getReference(User.class, caller))
                        .mimeType(row.getContentType()).fileSize(row.getFileSize()).mediaType(MediaType.IMAGE).build());
                row.setMediaAssetId(asset.getId());
                row.setChecksum(checksum);
                row.setStatus(RestorationUploadStatus.VERIFIED);
                row.setLeaseUntil(null);
                row.setClaimToken(null);
                uploads.flush();
                audit.append(new AuditEntry(caller, "RESTORATION_UPLOAD_VERIFIED", "RESTORATION_UPLOAD", row.getId(),
                        Map.of("version", row.getVersion())));
                log.info("Restoration upload verified uploadId={} clanId={} normalizedBytes={} mediaId={}",
                        row.getId(), clanId, normalized.length, asset.getId());
                return RestorationMapper.upload(row, null);
            });
        } catch (RuntimeException ex) {
            log.warn("Restoration upload verification failed uploadId={} clanId={} errorType={} message={}",
                    uploadId, clanId, ex.getClass().getSimpleName(), ex.getMessage(), ex);
            tx(() -> {
                access.member(caller, clanId);
                var row = uploadRow(clanId, uploadId, caller);
                if (Objects.equals(row.getClaimToken(), claim.getClaimToken())) {
                    row.setStatus(RestorationUploadStatus.PENDING);
                    row.setLeaseUntil(null);
                    row.setClaimToken(null);
                }
                return true;
            });
            throw ex;
        }
    }

    @Override
    public RestorationResponse create(Long clanId, RestorationCreateRequest input, String key) {
        noTransaction();
        RestorationInput.key(key);
        if (input == null || input.uploadId() <= 0 || input.uploadVersion() < 0 || input.mode() == null) {
            throw RestorationException.invalid();
        }
        long caller = access.caller();
        return tx(() -> {
            access.member(caller, clanId);
            var source = uploadRow(clanId, input.uploadId(), caller);
            String digest = RestorationImages.checksum((input.uploadId() + ":" + input.uploadVersion() + ":"
                    + source.getChecksum() + ":" + input.mode() + ":V1").getBytes(StandardCharsets.UTF_8));
            var replay = requests.findByClanIdAndRequesterIdAndIdempotencyKey(clanId, caller, key);
            if (replay.isPresent()) {
                if (!digest.equals(replay.get().getRequestDigest())) {
                    throw RestorationException.conflict("IDEMPOTENCY");
                }
                return RestorationMapper.response(replay.get());
            }
            if (source.getStatus() != RestorationUploadStatus.VERIFIED || source.getVersion() != input.uploadVersion()) {
                throw RestorationException.conflict("SOURCE_VERSION");
            }
            if (!policy.current().isRetroRequestsEnabled()) {
                throw RestorationException.unavailable();
            }
            storage.requireReady();
            var config = providers.current();
            var available = quota.read(clanId, null);
            if (available.remaining() < 1) {
                throw RestorationException.conflict("QUOTA_EXCEEDED");
            }
            var row = RestorationRequest.builder().originalMedia(em.getReference(MediaAsset.class, source.getMediaAssetId()))
                    .requester(em.getReference(User.class, caller)).status(RestorationStatus.PENDING).build();
            row.setClanId(clanId);
            row.setSubscriptionPeriodId(quota.admissionPeriodId(clanId));
            row.setSourceUploadId(source.getId());
            row.setQuotaState(RestorationQuotaState.RESERVED);
            row.setMode(input.mode());
            row.setIdempotencyKey(key);
            row.setRequestDigest(digest);
            row.setProviderCode(config.provider());
            row.setModel(config.model());
            row.setPromptVersion(config.promptVersion());
            row.setAdapterConfigRevision(config.revision());
            row.setQueuedAt(Instant.now());
            requests.saveAndFlush(row);
            journal.append(row, caller, "ADMITTED");
            log.info("Restoration request admitted requestId={} clanId={} uploadId={} mode={} provider={} model={} periodId={} remainingBefore={}",
                    row.getId(), clanId, source.getId(), row.getMode(), row.getProviderCode(), row.getModel(),
                    row.getSubscriptionPeriodId(), available.remaining());
            return RestorationMapper.response(row);
        });
    }

    @Override
    public RestorationResponse retry(Long clanId, Long requestId, String key) {
        noTransaction();
        RestorationInput.key(key);
        long caller = access.caller();
        RestorationCreateRequest input = tx(() -> {
            access.member(caller, clanId);
            var target = requestRow(clanId, requestId);
            boolean retryableFailed = target.getStatus() == RestorationStatus.FAILED
                    && target.getQuotaState() == RestorationQuotaState.RELEASED;
            boolean retryableDone = target.getStatus() == RestorationStatus.DONE
                    && target.getQuotaState() == RestorationQuotaState.CONSUMED;
            if (!retryableFailed && !retryableDone) {
                throw RestorationException.conflict("RETRY_STATE");
            }
            var source = uploadRow(clanId, target.getSourceUploadId(), caller);
            if (source.getStatus() != RestorationUploadStatus.VERIFIED) {
                throw RestorationException.conflict("RETRY_SOURCE");
            }
            return new RestorationCreateRequest(source.getId(), source.getVersion(), target.getMode());
        });
        return create(clanId, input, key);
    }

    @Override
    public RestorationResponse detail(Long clanId, Long id) {
        return tx(() -> {
            access.member(access.caller(), clanId);
            return RestorationMapper.response(requestRow(clanId, id));
        });
    }

    @Override
    public RestorationResponse saveToAlbum(Long clanId, Long id, long albumId) {
        if (albumId <= 0) throw RestorationException.invalid();
        return tx(() -> {
            long caller = access.caller();
            access.member(caller, clanId);
            var row = requestRow(clanId, id);
            if (row.getStatus() != RestorationStatus.DONE || row.getRestoredMedia() == null
                    || row.getResultKey() == null) {
                throw RestorationException.conflict("RESULT_NOT_READY");
            }
            var album = em.find(MediaAlbum.class, albumId);
            if (album == null || !clanId.equals(album.getClan().getId())) throw RestorationException.missing();
            var asset = row.getRestoredMedia();
            if (asset.getAlbum() != null) {
                if (asset.getAlbum().getId() != albumId) throw RestorationException.conflict("ALREADY_SAVED");
                return RestorationMapper.response(row);
            }
            asset.setAlbum(album);
            asset.setFileUrl(RestorationAlbumFiles.reference(id));
            asset.setCaption("Ảnh phục hồi bằng AI");
            media.flush();
            audit.append(new AuditEntry(caller, "RESTORATION_SAVED_TO_ALBUM", "RESTORATION_REQUEST", id,
                    Map.of("albumId", albumId, "mediaAssetId", asset.getId())));
            return RestorationMapper.response(row);
        });
    }

    @Override
    public RestorationResponse cancel(Long clanId, Long id, long version) {
        return tx(() -> {
            long caller = access.caller();
            access.member(caller, clanId);
            var row = requestRow(clanId, id);
            if (row.getVersion() != version) {
                throw RestorationException.conflict("VERSION");
            }
            if (row.getStatus() != RestorationStatus.PENDING) {
                throw RestorationException.conflict("STATE");
            }
            row.setStatus(RestorationStatus.CANCELLED);
            row.setQuotaState(RestorationQuotaState.RELEASED);
            row.setLeaseUntil(null);
            row.setDispatchToken(null);
            row.setCompletedAt(Instant.now());
            journal.append(row, caller, "CANCELLED_BEFORE_DISPATCH");
            return RestorationMapper.response(row);
        });
    }

    @Override
    public PageResponse<RestorationResponse> list(Long clanId, RestorationStatus status, int page, int size) {
        return tx(() -> {
            access.member(access.caller(), clanId);
            return page(clanId, access.caller(), null, status, null, null, null, page, size);
        });
    }

    @Override
    public PrivateMediaFileResponse download(Long clanId, Long id, boolean original) {
        noTransaction();
        long caller = access.caller();
        String key = tx(() -> downloadKey(caller, clanId, id, original));
        var file = storage.download(key);
        return tx(() -> {
            if (!key.equals(downloadKey(caller, clanId, id, original))) {
                throw RestorationException.missing();
            }
            return file;
        });
    }

    @Override
    public RestorationUsageResponse usage(Long clanId, Long periodId) {
        return tx(() -> {
            access.member(access.caller(), clanId);
            return quota.read(clanId, periodId);
        });
    }

    @Override
    public PageResponse<RestorationResponse> adminList(Long clanId, Long periodId, RestorationStatus status,
            RestorationQuotaState quotaState, Instant from, Instant to, int page, int size) {
        return tx(() -> {
            admin.require();
            return page(clanId, null, periodId, status, quotaState, from, to, page, size);
        });
    }

    @Override
    public RestorationUsageResponse adminUsage(Long clanId, Long periodId) {
        return tx(() -> {
            admin.require();
            if (em.find(Clan.class, clanId, LockModeType.PESSIMISTIC_READ) == null) {
                throw RestorationException.missing();
            }
            return quota.read(clanId, periodId);
        });
    }

    private String downloadKey(long caller, Long clanId, Long id, boolean original) {
        access.member(caller, clanId);
        var row = requestRow(clanId, id);
        if (!original && row.getStatus() != RestorationStatus.DONE) {
            throw RestorationException.conflict("RESULT_NOT_READY");
        }
        return original ? uploads.findById(row.getSourceUploadId()).orElseThrow(RestorationException::missing).getSealedKey()
                : row.getResultKey();
    }

    private PageResponse<RestorationResponse> page(Long clanId, Long requesterId, Long periodId, RestorationStatus status,
            RestorationQuotaState quotaState, Instant from, Instant to, int page, int size) {
        RestorationInput.page(page, size);
        if (clanId != null && clanId <= 0 || periodId != null && periodId <= 0
                || from != null && to != null && from.isAfter(to)) {
            throw RestorationException.invalid();
        }
        Specification<RestorationRequest> query = (r, q, cb) -> cb.isNotNull(r.get("clanId"));
        if (requesterId != null) {
            query = query.and((r, q, cb) -> cb.equal(r.get("requester").get("id"), requesterId));
        }
        if (clanId != null) {
            query = query.and((r, q, cb) -> cb.equal(r.get("clanId"), clanId));
        }
        if (periodId != null) {
            query = query.and((r, q, cb) -> cb.equal(r.get("subscriptionPeriodId"), periodId));
        }
        if (status != null) {
            query = query.and((r, q, cb) -> cb.equal(r.get("status"), status));
        }
        if (quotaState != null) {
            query = query.and((r, q, cb) -> cb.equal(r.get("quotaState"), quotaState));
        }
        if (from != null) {
            query = query.and((r, q, cb) -> cb.greaterThanOrEqualTo(r.get("queuedAt"), from));
        }
        if (to != null) {
            query = query.and((r, q, cb) -> cb.lessThanOrEqualTo(r.get("queuedAt"), to));
        }
        return PageResponse.from(requests.findAll(query, PageRequest.of(page, size, Sort.by("id").descending()))
                .map(RestorationMapper::response));
    }

    private RestorationRequest requestRow(Long clanId, Long id) {
        var row = requests.findById(id).orElseThrow(RestorationException::missing);
        em.refresh(row, LockModeType.PESSIMISTIC_WRITE);
        if (!clanId.equals(row.getClanId()) || !Objects.equals(access.caller(), row.getRequester().getId())) {
            throw RestorationException.missing();
        }
        return row;
    }

    private RestorationUpload uploadRow(Long clanId, Long id, long caller) {
        var row = uploads.findById(id).orElseThrow(RestorationException::missing);
        em.refresh(row, LockModeType.PESSIMISTIC_WRITE);
        if (!clanId.equals(row.getClanId()) || !Objects.equals(caller, row.getUploaderId())) {
            throw RestorationException.missing();
        }
        return row;
    }

    private String key(String kind, Long clanId) {
        return "restoration/" + kind + "/" + clanId + "/" + UUID.randomUUID();
    }

    private <T> T tx(Supplier<T> work) {
        return transactions.execute(status -> work.get());
    }

    private void noTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Restoration I/O requires a non-transactional caller");
        }
    }
}
