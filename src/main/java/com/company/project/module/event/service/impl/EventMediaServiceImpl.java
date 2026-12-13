package com.company.project.module.event.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.dto.request.EventListRequest;
import com.company.project.module.event.dto.request.EventMediaUploadRequest;
import com.company.project.module.event.dto.response.EventMediaChangeResponse;
import com.company.project.module.event.dto.response.EventMediaResponse;
import com.company.project.module.event.dto.response.EventMediaUploadResponse;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.entity.EventMediaUpload;
import com.company.project.module.event.enums.EventMediaUploadStatus;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.mapper.EventMapper;
import com.company.project.module.event.mapper.EventMediaMapper;
import com.company.project.module.event.repository.EventMediaUploadRepository;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.service.EventMediaService;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.event.support.EventReferenceGuard;
import com.company.project.module.event.support.EventValidation;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.storage.support.ImageUploadPolicy;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

@Service
class EventMediaServiceImpl implements EventMediaService {
    private final EventAuthorization auth;
    private final EventReferenceGuard references;
    private final EventRepository events;
    private final EventMediaUploadRepository uploads;
    private final MediaAssetRepository assets;
    private final EventMapper eventMapper;
    private final EventMediaMapper mapper;
    private final StorageService storage;
    private final TransactionTemplate transactions;
    private final EntityManager em;

    EventMediaServiceImpl(EventAuthorization auth, EventReferenceGuard references, EventRepository events,
            EventMediaUploadRepository uploads, MediaAssetRepository assets, EventMapper eventMapper,
            EventMediaMapper mapper, StorageService storage, PlatformTransactionManager manager, EntityManager em) {
        this.auth = auth;
        this.references = references;
        this.events = events;
        this.uploads = uploads;
        this.assets = assets;
        this.eventMapper = eventMapper;
        this.mapper = mapper;
        this.storage = storage;
        this.em = em;
        transactions = new TransactionTemplate(manager);
        transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public EventMediaUploadResponse upload(Long callerId, Long clanId, Long eventId, EventMediaUploadRequest request) {
        noAmbientTransaction();
        if (request == null) {
            throw EventException.invalidRequest();
        }
        ImageUploadPolicy.size(request.fileSize());
        String extension = ImageUploadPolicy.extension(request.contentType());
        Ticket issued = tx(() -> {
            Event event = write(callerId, clanId, eventId, request.expectedVersion());
            EventMediaUpload ticket = uploads.saveAndFlush(EventMediaUpload.builder().event(event)
                    .uploader(auth.caller(callerId)).eventVersion(event.getVersion()).sourceMemberId(memberId(event))
                    .sourceKey(key("event-media-pending", eventId, extension)).contentType(request.contentType())
                    .fileSize(request.fileSize()).expiresAt(Instant.now().plusSeconds(300)).build());
            return snapshot(ticket, null);
        });
        PrivateMediaFileResponse file = storage.privateMediaUpload(issued.sourceKey(), issued.mime(), issued.size());
        tx(() -> {
            Event event = write(callerId, clanId, eventId, request.expectedVersion());
            EventMediaUpload ticket = ticket(issued.id(), eventId, callerId);
            binding(event, ticket);
            unexpired(ticket);
            return true;
        });
        return new EventMediaUploadResponse(issued.id(), request.expectedVersion(), file);
    }

    @Override
    public EventMediaChangeResponse finalizeUpload(
            Long callerId, Long clanId, Long eventId, Long uploadId, long expectedVersion) {
        noAmbientTransaction();
        Ticket claim = tx(() -> {
            Event event = writable(callerId, clanId, eventId);
            EventValidation.version(expectedVersion);
            EventMediaUpload ticket = ticket(uploadId, eventId, callerId);
            binding(event, ticket);
            if (ticket.getStatus() == EventMediaUploadStatus.VERIFIED) {
                // Retry is read-only: a detached asset is never silently attached again.
                attached(eventId, ticket.getAsset().getId());
                return snapshot(ticket, response(event, ticket.getAsset()));
            }
            version(event, expectedVersion);
            if (ticket.getEventVersion() != expectedVersion) {
                throw EventException.versionConflict();
            }
            unexpired(ticket);
            if (ticket.getStatus() == EventMediaUploadStatus.VERIFYING
                    && ticket.getLeaseUntil().isAfter(Instant.now())) {
                throw EventException.stateConflict();
            }
            ticket.setStatus(EventMediaUploadStatus.VERIFYING);
            ticket.setClaimToken(UUID.randomUUID().toString());
            ticket.setLeaseUntil(Instant.now().plusSeconds(90));
            ticket.setSealedKey(key("event-media", eventId, ImageUploadPolicy.extension(ticket.getContentType())));
            uploads.flush();
            return snapshot(ticket, null);
        });
        if (claim.response() != null) {
            return claim.response();
        }
        try {
            String sealed = storage.sealPrivateMedia(claim.sourceKey(), claim.sealedKey(), claim.mime(), claim.size());
            if (!claim.sealedKey().equals(sealed)) {
                throw EventException.stateConflict();
            }
            return tx(() -> {
                Event event = write(callerId, clanId, eventId, expectedVersion);
                EventMediaUpload ticket = ticket(uploadId, eventId, callerId);
                binding(event, ticket);
                if (ticket.getStatus() != EventMediaUploadStatus.VERIFYING
                        || !Objects.equals(ticket.getClaimToken(), claim.token())
                        || !ticket.getLeaseUntil().isAfter(Instant.now())) {
                    throw EventException.stateConflict();
                }
                MediaAsset asset = assets.save(MediaAsset.builder().uploader(ticket.getUploader())
                        .mediaType(MediaType.IMAGE).mimeType(ticket.getContentType()).fileSize(ticket.getFileSize()).build());
                event.getMediaAssets().add(asset);
                ticket.setAsset(asset);
                ticket.setStatus(EventMediaUploadStatus.VERIFIED);
                ticket.setClaimToken(null);
                ticket.setLeaseUntil(null);
                touch(event);
                events.flush();
                return response(event, asset);
            });
        } catch (RuntimeException ex) {
            try {
                release(claim, eventId);
            } catch (RuntimeException releaseFailure) {
                ex.addSuppressed(releaseFailure);
            }
            throw ex;
        }
    }

    @Override
    public PageResponse<EventMediaResponse> list(Long callerId, Long clanId, Long eventId, int page, int size) {
        new EventListRequest(page, size, null, null, null, null);
        return tx(() -> {
            Event event = readable(callerId, clanId, eventId);
            var result = uploads.attached(eventId, memberId(event),
                    callerId.equals(event.getClan().getOwner().getId()), PageRequest.of(page, size));
            return PageResponse.from(result, result.getContent().stream().map(u -> mapper.toResponse(u.getAsset())).toList());
        });
    }

    @Override
    public EventMediaChangeResponse attach(Long callerId, Long clanId, Long eventId, Long assetId, long expectedVersion) {
        return tx(() -> {
            Event event = write(callerId, clanId, eventId, expectedVersion);
            EventMediaUpload ticket = verified(event, assetId);
            if (uploads.attachmentCount(eventId, assetId) == 0) {
                event.getMediaAssets().add(ticket.getAsset());
            }
            touch(event);
            events.flush();
            return response(event, ticket.getAsset());
        });
    }

    @Override
    public void detach(Long callerId, Long clanId, Long eventId, Long assetId, long expectedVersion) {
        tx(() -> {
            Event event = write(callerId, clanId, eventId, expectedVersion);
            managed(event, assetId);
            attached(eventId, assetId);
            event.getMediaAssets().removeIf(asset -> assetId.equals(asset.getId()));
            touch(event);
            events.flush();
            return true;
        });
    }

    @Override
    public PrivateMediaFileResponse download(Long callerId, Long clanId, Long eventId, Long assetId) {
        noAmbientTransaction();
        String sealed = tx(() -> downloadKey(callerId, clanId, eventId, assetId));
        PrivateMediaFileResponse file = storage.privateMediaDownload(sealed);
        tx(() -> {
            if (!sealed.equals(downloadKey(callerId, clanId, eventId, assetId))) {
                throw EventAuthorization.notFound();
            }
            return true;
        });
        return file;
    }

    private String downloadKey(Long callerId, Long clanId, Long eventId, Long assetId) {
        Event event = readable(callerId, clanId, eventId);
        EventMediaUpload ticket = verified(event, assetId);
        attached(eventId, assetId);
        if (!assets.isReadable(assetId, callerId.equals(event.getClan().getOwner().getId()))) {
            throw EventAuthorization.notFound();
        }
        return ticket.getSealedKey();
    }

    private Event writable(Long callerId, Long clanId, Long eventId) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireWrite(caller, clan);
        Event event = locked(clanId, eventId);
        if (event.getStatus() == EventStatus.CANCELLED) {
            throw EventException.stateConflict();
        }
        return event;
    }

    private Event write(Long callerId, Long clanId, Long eventId, long expectedVersion) {
        Event event = writable(callerId, clanId, eventId);
        version(event, expectedVersion);
        return event;
    }

    private Event readable(Long callerId, Long clanId, Long eventId) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireRead(caller, clan);
        Event event;
        try {
            event = locked(clanId, eventId);
        } catch (EventException ex) {
            if ("EVENT_PRIVACY_HOLD".equals(ex.getErrorCode())) {
                throw EventAuthorization.notFound();
            }
            throw ex;
        }
        events.findVisibleById(clanId, eventId, auth.canManageEvents(caller, clan),
                auth.readableBranches(caller, clan), auth.managedBranches(caller, clan)).orElseThrow(EventAuthorization::notFound);
        return event;
    }

    private Event locked(Long clanId, Long eventId) {
        EventAuthorization.requireId(eventId);
        var trees = references.lockTrees(clanId, eventId, null);
        Event event = events.findOneByIdAndClanId(eventId, clanId).orElseThrow(EventAuthorization::notFound);
        references.requireCurrent(event, trees);
        references.resolve(clanId, eventMapper.toValues(event), memberId(event), false);
        return event;
    }

    private EventMediaUpload ticket(Long id, Long eventId, Long callerId) {
        EventAuthorization.requireId(id);
        EventMediaUpload ticket = uploads.locked(id, eventId).orElseThrow(EventAuthorization::notFound);
        if (!callerId.equals(ticket.getUploader().getId())) {
            throw EventAuthorization.notFound();
        }
        return ticket;
    }

    private EventMediaUpload verified(Event event, Long assetId) {
        EventMediaUpload ticket = managed(event, assetId);
        binding(event, ticket);
        return ticket;
    }

    private EventMediaUpload managed(Event event, Long assetId) {
        EventAuthorization.requireId(assetId);
        EventMediaUpload ticket = uploads.findByAssetIdAndEventId(assetId, event.getId())
                .filter(u -> u.getStatus() == EventMediaUploadStatus.VERIFIED).orElseThrow(EventAuthorization::notFound);
        return ticket;
    }

    private void binding(Event event, EventMediaUpload ticket) {
        if (!Objects.equals(memberId(event), ticket.getSourceMemberId())) {
            throw EventAuthorization.notFound();
        }
    }

    private Long memberId(Event event) {
        return event.getRelatedMember() == null ? null : event.getRelatedMember().getId();
    }

    private void attached(Long eventId, Long assetId) {
        if (uploads.attachmentCount(eventId, assetId) != 1) {
            throw EventAuthorization.notFound();
        }
    }

    private void version(Event event, long expectedVersion) {
        EventValidation.version(expectedVersion);
        if (event.getVersion() != expectedVersion) {
            throw EventException.versionConflict();
        }
    }

    private void unexpired(EventMediaUpload ticket) {
        if (!ticket.getExpiresAt().isAfter(Instant.now())) {
            throw EventException.stateConflict();
        }
    }

    private EventMediaChangeResponse response(Event event, MediaAsset asset) {
        return new EventMediaChangeResponse(event.getVersion(), mapper.toResponse(asset));
    }

    private Ticket snapshot(EventMediaUpload ticket, EventMediaChangeResponse response) {
        return new Ticket(ticket.getId(), ticket.getSourceKey(), ticket.getSealedKey(), ticket.getContentType(),
                ticket.getFileSize(), ticket.getClaimToken(), response);
    }

    private String key(String prefix, Long eventId, String extension) {
        return prefix + "/" + eventId + "/" + UUID.randomUUID() + extension;
    }

    private void touch(Event event) {
        LocalDateTime now = LocalDateTime.now();
        event.setUpdatedAt(now.equals(event.getUpdatedAt()) ? now.plusNanos(1000) : now);
    }

    private void release(Ticket claim, Long eventId) {
        // A failed or late provider response must not release a newer claim or resurrect a deleted Event.
        tx(() -> {
            uploads.locked(claim.id(), eventId).filter(u -> Objects.equals(u.getClaimToken(), claim.token()))
                    .ifPresent(u -> {
                        u.setStatus(EventMediaUploadStatus.PENDING);
                        u.setClaimToken(null);
                        u.setLeaseUntil(null);
                        u.setSealedKey(null);
                    });
            return true;
        });
    }

    private <T> T tx(Supplier<T> work) {
        return transactions.execute(status -> {
            // OSIV can retain entities between short phases. Always hydrate again after acquiring the locks.
            em.clear();
            return work.get();
        });
    }

    private void noAmbientTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Media provider operations require a nontransactional caller");
        }
    }

    private record Ticket(Long id, String sourceKey, String sealedKey, String mime, long size,
            String token, EventMediaChangeResponse response) { }
}
