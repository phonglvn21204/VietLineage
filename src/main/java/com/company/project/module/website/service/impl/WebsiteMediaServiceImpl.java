package com.company.project.module.website.service.impl;

import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.storage.support.WebsiteMediaPolicy;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.dto.request.CreateWebsiteMediaUploadRequest;
import com.company.project.module.website.dto.response.WebsiteMediaAssetResponse;
import com.company.project.module.website.dto.response.WebsiteMediaUploadResponse;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.entity.WebsiteMediaUpload;
import com.company.project.module.website.enums.PostStatus;
import com.company.project.module.website.enums.WebsiteMediaUploadStatus;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.PostRepository;
import com.company.project.module.website.repository.WebsiteMediaUploadRepository;
import com.company.project.module.website.service.WebsiteMediaService;
import com.company.project.module.website.support.PostMediaSupport;
import com.company.project.module.website.support.WebsiteAuthorization;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

@Service
class WebsiteMediaServiceImpl implements WebsiteMediaService {
    private static final long UPLOAD_TTL_SECONDS = 300;
    private static final long LEASE_SECONDS = 90;

    private final ClanWebsiteRepository websites;
    private final PostRepository posts;
    private final WebsiteMediaUploadRepository uploads;
    private final MediaAssetRepository assets;
    private final WebsiteAuthorization authority;
    private final PostMediaSupport mediaSupport;
    private final StorageService storage;
    private final AuditLogRepository audit;
    private final EntityManager em;
    private final TransactionTemplate transactions;

    WebsiteMediaServiceImpl(
            ClanWebsiteRepository websites,
            PostRepository posts,
            WebsiteMediaUploadRepository uploads,
            MediaAssetRepository assets,
            WebsiteAuthorization authority,
            PostMediaSupport mediaSupport,
            StorageService storage,
            AuditLogRepository audit,
            EntityManager em,
            PlatformTransactionManager manager) {
        this.websites = websites;
        this.posts = posts;
        this.uploads = uploads;
        this.assets = assets;
        this.authority = authority;
        this.mediaSupport = mediaSupport;
        this.storage = storage;
        this.audit = audit;
        this.em = em;
        this.transactions = new TransactionTemplate(manager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public WebsiteMediaUploadResponse upload(Long userId, Long clanId, CreateWebsiteMediaUploadRequest request) {
        noAmbientTransaction();
        if (request == null) {
            throw WebsiteException.invalid();
        }
        String extension = WebsiteMediaPolicy.extension(request.contentType());
        MediaType mediaType = WebsiteMediaPolicy.mediaType(request.contentType());
        Ticket issued = tx(() -> {
            ClanWebsite website = ownerWebsite(userId, clanId, true);
            WebsiteMediaUpload ticket = uploads.saveAndFlush(WebsiteMediaUpload.builder()
                    .website(website)
                    .uploader(em.getReference(User.class, userId))
                    .sourceKey(key("website-media-pending", clanId, extension))
                    .fileName(request.fileName())
                    .contentType(request.contentType())
                    .fileSize(request.fileSize())
                    .expiresAt(Instant.now().plusSeconds(UPLOAD_TTL_SECONDS))
                    .build());
            return snapshot(ticket, null);
        });
        PrivateMediaFileResponse signed = storage.websiteMediaUpload(issued.sourceKey(), issued.mime(), issued.size());
        tx(() -> {
            ClanWebsite website = ownerWebsite(userId, clanId, false);
            WebsiteMediaUpload ticket = upload(issued.id(), website.getId());
            unexpired(ticket);
            return true;
        });
        return new WebsiteMediaUploadResponse(
                issued.id(),
                request.fileName(),
                request.contentType(),
                request.fileSize(),
                mediaType,
                signed);
    }

    @Override
    public WebsiteMediaAssetResponse finalizeUpload(Long userId, Long clanId, Long uploadId) {
        noAmbientTransaction();
        if (uploadId == null || uploadId <= 0) {
            throw WebsiteAuthorization.notFound();
        }
        Ticket claim = tx(() -> {
            ClanWebsite website = ownerWebsite(userId, clanId, true);
            WebsiteMediaUpload ticket = uploads.locked(uploadId, website.getId())
                    .orElseThrow(WebsiteAuthorization::notFound);
            if (ticket.getStatus() == WebsiteMediaUploadStatus.VERIFIED) {
                return snapshot(ticket, assetResponse(ticket));
            }
            unexpired(ticket);
            if (ticket.getStatus() == WebsiteMediaUploadStatus.VERIFYING
                    && ticket.getLeaseUntil().isAfter(Instant.now())) {
                throw WebsiteException.state();
            }
            String extension = WebsiteMediaPolicy.extension(ticket.getContentType());
            ticket.setStatus(WebsiteMediaUploadStatus.VERIFYING);
            ticket.setClaimToken(UUID.randomUUID().toString());
            ticket.setLeaseUntil(Instant.now().plusSeconds(LEASE_SECONDS));
            ticket.setSealedKey(key("website-media", clanId, extension));
            uploads.flush();
            return snapshot(ticket, null);
        });
        if (claim.response() != null) {
            return claim.response();
        }
        try {
            String sealed = storage.sealWebsiteMedia(claim.sourceKey(), claim.sealedKey(), claim.mime(), claim.size());
            if (!claim.sealedKey().equals(sealed)) {
                throw WebsiteException.state();
            }
            return tx(() -> {
                ClanWebsite website = ownerWebsite(userId, clanId, true);
                WebsiteMediaUpload ticket = uploads.locked(uploadId, website.getId())
                        .orElseThrow(WebsiteAuthorization::notFound);
                if (ticket.getStatus() != WebsiteMediaUploadStatus.VERIFYING
                        || !Objects.equals(ticket.getClaimToken(), claim.token())
                        || !ticket.getLeaseUntil().isAfter(Instant.now())) {
                    throw WebsiteException.state();
                }
                MediaType mediaType = WebsiteMediaPolicy.mediaType(ticket.getContentType());
                MediaAsset asset = assets.save(MediaAsset.builder()
                        .uploader(ticket.getUploader())
                        .mediaType(mediaType)
                        .mimeType(ticket.getContentType())
                        .fileSize(ticket.getFileSize())
                        .build());
                ticket.setAsset(asset);
                ticket.setStatus(WebsiteMediaUploadStatus.VERIFIED);
                ticket.setClaimToken(null);
                ticket.setLeaseUntil(null);
                uploads.flush();
                audit.saveAndFlush(AuditLog.builder()
                        .actor(em.getReference(User.class, userId))
                        .action("WEBSITE_MEDIA_FINALIZE")
                        .entityType("WEBSITE_MEDIA")
                        .entityId(asset.getId())
                        .details("{\"websiteId\":" + website.getId() + "}")
                        .build());
                return assetResponse(ticket);
            });
        } catch (RuntimeException ex) {
            try {
                release(claim, clanId);
            } catch (RuntimeException releaseFailure) {
                ex.addSuppressed(releaseFailure);
            }
            throw ex;
        }
    }

    @Override
    public PrivateMediaFileResponse ownerAssetDownload(Long userId, Long clanId, Long assetId, boolean inline) {
        noAmbientTransaction();
        PostMediaSupport.DownloadTarget target = tx(() -> {
            ClanWebsite website = ownerWebsite(userId, clanId, false);
            return mediaSupport.resolveDownloadTarget(website, assetId);
        });
        PrivateMediaFileResponse signed = mediaSupport.signDownload(target, inline);
        tx(() -> {
            ClanWebsite website = ownerWebsite(userId, clanId, false);
            if (!Objects.equals(target, mediaSupport.resolveDownloadTarget(website, assetId))) {
                throw WebsiteAuthorization.notFound();
            }
            return true;
        });
        return signed;
    }

    @Override
    public PrivateMediaFileResponse ownerPostMediaDownload(
            Long userId, Long clanId, Long postId, Long assetId, boolean inline) {
        noAmbientTransaction();
        PostMediaSupport.DownloadTarget target = tx(() -> ownerPostTarget(userId, clanId, postId, assetId));
        PrivateMediaFileResponse signed = mediaSupport.signDownload(target, inline);
        tx(() -> {
            if (!Objects.equals(target, ownerPostTarget(userId, clanId, postId, assetId))) {
                throw WebsiteAuthorization.notFound();
            }
            return true;
        });
        return signed;
    }

    @Override
    public PrivateMediaFileResponse memberPostMediaDownload(
            Long userId, Long clanId, String postSlug, Long assetId, boolean inline) {
        noAmbientTransaction();
        PostMediaSupport.DownloadTarget target = tx(() -> memberPostTarget(userId, clanId, postSlug, assetId));
        PrivateMediaFileResponse signed = mediaSupport.signDownload(target, inline);
        tx(() -> {
            if (!Objects.equals(target, memberPostTarget(userId, clanId, postSlug, assetId))) {
                throw WebsiteAuthorization.notFound();
            }
            return true;
        });
        return signed;
    }

    private PostMediaSupport.DownloadTarget ownerPostTarget(Long userId, Long clanId, Long postId, Long assetId) {
        if (postId == null || postId <= 0) {
            throw WebsiteAuthorization.notFound();
        }
        ClanWebsite website = ownerWebsite(userId, clanId, false);
        Post post = posts.findByIdAndWebsiteId(postId, website.getId())
                .orElseThrow(WebsiteAuthorization::notFound);
        if (post.getStatus() == PostStatus.DELETED || !mediaSupport.postContainsAsset(post, assetId)) {
            throw WebsiteAuthorization.notFound();
        }
        return mediaSupport.resolveDownloadTarget(website, assetId);
    }

    private PostMediaSupport.DownloadTarget memberPostTarget(Long userId, Long clanId, String postSlug, Long assetId) {
        authority.caller(userId);
        Post post = posts.readableDetail(clanId, userId, postSlug)
                .orElseThrow(WebsiteAuthorization::notFound);
        if (!mediaSupport.postContainsAsset(post, assetId)) {
            throw WebsiteAuthorization.notFound();
        }
        return mediaSupport.resolveDownloadTarget(post.getWebsite(), assetId);
    }

    private ClanWebsite ownerWebsite(Long userId, Long clanId, boolean write) {
        authority.owner(userId, clanId, write);
        if (!write) {
            return websites.findByClanId(clanId).orElseThrow(WebsiteAuthorization::notFound);
        }
        Long id = websites.lockId(clanId).orElseThrow(WebsiteAuthorization::notFound);
        ClanWebsite website = websites.findById(id).orElseThrow(WebsiteAuthorization::notFound);
        em.refresh(website);
        return website;
    }

    private WebsiteMediaUpload upload(Long uploadId, Long websiteId) {
        return uploads.findByIdAndWebsiteId(uploadId, websiteId).orElseThrow(WebsiteAuthorization::notFound);
    }

    private void unexpired(WebsiteMediaUpload ticket) {
        if (!ticket.getExpiresAt().isAfter(Instant.now())) {
            throw WebsiteException.state();
        }
    }

    private void release(Ticket claim, Long clanId) {
        tx(() -> {
            ClanWebsite website = websites.findByClanId(clanId).orElse(null);
            if (website == null) {
                return true;
            }
            uploads.locked(claim.id(), website.getId()).ifPresent(ticket -> {
                if (ticket.getStatus() == WebsiteMediaUploadStatus.VERIFYING
                        && Objects.equals(ticket.getClaimToken(), claim.token())) {
                    ticket.setStatus(WebsiteMediaUploadStatus.PENDING);
                    ticket.setClaimToken(null);
                    ticket.setLeaseUntil(null);
                    ticket.setSealedKey(null);
                }
            });
            return true;
        });
    }

    private WebsiteMediaAssetResponse assetResponse(WebsiteMediaUpload ticket) {
        MediaAsset asset = ticket.getAsset();
        return new WebsiteMediaAssetResponse(
                asset.getId(),
                asset.getMediaType(),
                ticket.getContentType(),
                ticket.getFileSize(),
                ticket.getFileName());
    }

    private Ticket snapshot(WebsiteMediaUpload ticket, WebsiteMediaAssetResponse response) {
        return new Ticket(
                ticket.getId(),
                ticket.getSourceKey(),
                ticket.getSealedKey(),
                ticket.getContentType(),
                ticket.getFileSize(),
                ticket.getClaimToken(),
                response);
    }

    private String key(String prefix, Long clanId, String extension) {
        return prefix + "/" + clanId + "/" + UUID.randomUUID() + extension;
    }

    private void noAmbientTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw WebsiteException.state();
        }
    }

    private <T> T tx(Supplier<T> work) {
        return transactions.execute(status -> work.get());
    }

    private record Ticket(
            Long id,
            String sourceKey,
            String sealedKey,
            String mime,
            long size,
            String token,
            WebsiteMediaAssetResponse response) {
    }
}
