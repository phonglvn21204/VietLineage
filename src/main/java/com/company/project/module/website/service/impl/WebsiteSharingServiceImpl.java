package com.company.project.module.website.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.website.dto.request.CreateAccessCodeRequest;
import com.company.project.module.website.dto.response.AccessCodeCreatedResponse;
import com.company.project.module.website.dto.response.AccessCodeResponse;
import com.company.project.module.website.dto.response.PostContentResponse;
import com.company.project.module.website.dto.response.PostSummaryResponse;
import com.company.project.module.website.dto.response.WebsiteContentResponse;
import com.company.project.module.website.dto.response.WebsiteGrantResponse;
import com.company.project.module.website.entity.AccessCode;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.entity.WebsiteAccessGrant;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.repository.AccessCodeRepository;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.PostRepository;
import com.company.project.module.website.repository.WebsiteAccessGrantRepository;
import com.company.project.module.website.repository.LocalSharingReads;
import com.company.project.module.website.repository.WebsiteThemeRepository;
import com.company.project.module.website.mapper.WebsiteMapper;
import com.company.project.module.website.service.WebsiteSharingService;
import com.company.project.module.website.support.PostMediaSupport;
import com.company.project.module.website.support.WebsiteAuthorization;
import com.company.project.module.website.support.WebsiteInput;
import com.company.project.module.website.support.WebsiteSecrets;
import com.company.project.module.website.support.WebsiteSharingClock;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class WebsiteSharingServiceImpl implements WebsiteSharingService {
    private final ClanWebsiteRepository websites;
    private final AccessCodeRepository codes;
    private final WebsiteAccessGrantRepository grants;
    private final PostRepository posts;
    private final WebsiteAuthorization authority;
    private final WebsiteSharingPolicy policy;
    private final WebsiteSharingClock clock;
    private final AuditLogRepository audit;
    private final EntityManager em;
    private final LocalSharingReads localReads;
    private final WebsiteThemeRepository themes;
    private final WebsiteMapper mapper;
    private final PostMediaSupport mediaSupport;

    @Override
    @Transactional
    public AccessCodeCreatedResponse create(Long userId, Long clanId, CreateAccessCodeRequest request) {
        ClanWebsite w = ownerWebsite(userId, clanId);
        policy.requireApproved();
        currentProtected(w, userId);
        Instant now = clock.now();
        policy.requireCode(w, now, request);
        Instant expiry = request.expiresAt() == null ? now.plusSeconds(7 * 86400) : request.expiresAt();
        if (!expiry.isAfter(now) || expiry.isAfter(now.plusSeconds(30 * 86400))) {
            throw WebsiteException.invalid();
        }
        String secret = WebsiteSecrets.generate();
        AccessCode code = codes.saveAndFlush(AccessCode.builder().website(w).trustedIssuance(true).codeDigest(WebsiteSecrets.digest(secret))
                .issuedAt(now).validUntil(expiry).issuingOwnerId(userId).issuedAudienceEpoch(w.getAudienceEpoch())
                .issuedAccessEpoch(w.getAccessEpoch()).maxUses(request.maxUses()).usedCount(0).isActive(true).build());
        record(userId, code, "WEBSITE_CODE_CREATE");
        return new AccessCodeCreatedResponse(metadata(code), secret);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<AccessCodeResponse> codes(Long userId, Long clanId, int page, int size) {
        page(page, size);
        authority.owner(userId, clanId, false);
        Long id = websites.findByClanId(clanId).orElseThrow(WebsiteAuthorization::notFound).getId();
        return PageResponse.from(codes.findByWebsiteIdOrderByIdDesc(id, PageRequest.of(page, size)).map(this::metadata));
    }

    @Override
    @Transactional
    public AccessCodeResponse revoke(Long userId, Long clanId, Long codeId, long version) {
        if (version < 0) {
            throw WebsiteException.invalid();
        }
        ClanWebsite w = ownerWebsite(userId, clanId);
        codes.lockId(w.getId(), codeId).orElseThrow(WebsiteAuthorization::notFound);
        AccessCode code = code(codeId);
        if (version != code.getVersion()) {
            throw WebsiteException.version();
        }
        if (!Boolean.TRUE.equals(code.getIsActive())) {
            throw WebsiteException.state();
        }
        code.setIsActive(false);
        codes.flush();
        record(userId, code, "WEBSITE_CODE_REVOKE");
        return metadata(code);
    }

    @Override
    @Transactional
    public WebsiteGrantResponse exchange(String slug, String secret) {
        policy.requireApproved();
        String digest = WebsiteSecrets.digest(secret);
        // Authority IDs are read as scalars before locking, never as cached entity state.
        Long ownerId = websites.candidateOwner(slug).orElseThrow(WebsiteAuthorization::notFound);
        Long clanId = websites.candidateClan(slug).orElseThrow(WebsiteAuthorization::notFound);
        User owner = em.find(User.class, ownerId, LockModeType.PESSIMISTIC_READ);
        if (owner == null) {
            throw WebsiteAuthorization.notFound();
        }
        em.refresh(owner);
        Clan clan = em.find(Clan.class, clanId, LockModeType.PESSIMISTIC_READ);
        if (clan == null) {
            throw WebsiteAuthorization.notFound();
        }
        em.refresh(clan);
        if (owner.getStatus() != UserStatus.ACTIVE || clan.getOwner() == null || !ownerId.equals(clan.getOwner().getId())) {
            throw WebsiteAuthorization.notFound();
        }
        ClanWebsite w = lockedWebsite(clanId);
        if (!Objects.equals(slug, w.getSlug())) {
            throw WebsiteAuthorization.notFound();
        }
        currentProtected(w, ownerId);
        Long id = codes.lockDigest(w.getId(), digest).orElseThrow(WebsiteAuthorization::notFound);
        AccessCode code = code(id);
        policy.requireExchange(w, code);
        Instant now = clock.now();
        if (!code.isTrustedIssuance() || !Boolean.TRUE.equals(code.getIsActive()) || !ownerId.equals(code.getIssuingOwnerId())
                || !Objects.equals(code.getIssuedAudienceEpoch(), w.getAudienceEpoch())
                || !Objects.equals(code.getIssuedAccessEpoch(), w.getAccessEpoch())
                || now.isBefore(code.getIssuedAt()) || !now.isBefore(code.getValidUntil()) || code.getUsedCount() >= code.getMaxUses()) {
            throw WebsiteAuthorization.notFound();
        }
        String token = WebsiteSecrets.generate();
        Instant expiry = now.plusSeconds(900).isBefore(code.getValidUntil()) ? now.plusSeconds(900) : code.getValidUntil();
        WebsiteAccessGrant grant = new WebsiteAccessGrant();
        grant.setWebsiteId(w.getId());
        grant.setAccessCodeId(code.getId());
        grant.setTokenDigest(WebsiteSecrets.digest(token));
        grant.setIssuedAt(now);
        grant.setExpiresAt(expiry);
        grant.setAudienceEpoch(w.getAudienceEpoch());
        grant.setAccessEpoch(w.getAccessEpoch());
        grants.saveAndFlush(grant);
        code.setUsedCount(code.getUsedCount() + 1);
        codes.flush();
        record(null, code, "WEBSITE_GRANT_ISSUE");
        return new WebsiteGrantResponse(token, expiry);
    }

    @Override
    public WebsiteContentResponse site(String slug, String token) {
        policy.requireApproved();
        var scope = policy.localScope(slug);
        if (scope != null) {
            return mapper.withConfiguration(localReads.site(scope, tokenDigest(token), clock.now(), policy));
        }
        return mapper.withConfiguration(websites.guest(slug, tokenDigest(token), clock.now(), policy.publicDisabled()).orElseThrow(WebsiteAuthorization::notFound));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<PostSummaryResponse> posts(String slug, String token, int page, int size) {
        policy.requireApproved();
        page(page, size);
        String digest = tokenDigest(token);
        Instant now = clock.now();
        var scope = policy.localScope(slug);
        if (scope != null) {
            return localReads.posts(scope, digest, now, page, size, policy);
        }
        websites.guest(slug, digest, now, policy.publicDisabled()).orElseThrow(WebsiteAuthorization::notFound);
        return PageResponse.from(posts.guest(slug, digest, now, policy.publicDisabled(), PageRequest.of(page, size)));
    }

    @Override
    public PostContentResponse post(String slug, String token, String postSlug) {
        policy.requireApproved();
        Post post = guestPostEntity(slug, token, postSlug);
        return mediaSupport.toContentResponse(post);
    }

    @Override
    public PrivateMediaFileResponse postMediaDownload(
            String slug, String token, String postSlug, Long assetId, boolean inline) {
        policy.requireApproved();
        Post post = guestPostEntity(slug, token, postSlug);
        if (!mediaSupport.postContainsAsset(post, assetId)) {
            throw WebsiteAuthorization.notFound();
        }
        PostMediaSupport.DownloadTarget target = mediaSupport.resolveDownloadTarget(post.getWebsite(), assetId);
        return mediaSupport.signDownload(target, inline);
    }

    private Post guestPostEntity(String slug, String token, String postSlug) {
        var scope = policy.localScope(slug);
        if (scope != null) {
            return localReads.postEntity(scope, tokenDigest(token), clock.now(), postSlug, policy);
        }
        return posts.guestPost(slug, tokenDigest(token), clock.now(), postSlug, policy.publicDisabled())
                .orElseThrow(WebsiteAuthorization::notFound);
    }

    private String tokenDigest(String token) {
        return token == null ? "" : WebsiteSecrets.digest(token);
    }

    private ClanWebsite ownerWebsite(Long userId, Long clanId) {
        authority.owner(userId, clanId, true);
        return lockedWebsite(clanId);
    }

    private ClanWebsite lockedWebsite(Long clanId) {
        ClanWebsite w = websites.findById(websites.lockId(clanId).orElseThrow(WebsiteAuthorization::notFound))
                .orElseThrow(WebsiteAuthorization::notFound);
        em.refresh(w);
        return w;
    }

    private AccessCode code(Long id) {
        AccessCode code = codes.findById(id).orElseThrow(WebsiteAuthorization::notFound);
        em.refresh(code);
        return code;
    }

    private void currentProtected(ClanWebsite w, Long ownerId) {
        if (w.getVisibility() != WebsiteVisibility.PROTECTED || !Boolean.TRUE.equals(w.getIsPublished())
                || !ownerId.equals(w.getPublishedOwnerId()) || w.getPublishedAt() == null
                || !Objects.equals(w.getPublishedAudienceEpoch(), w.getAudienceEpoch()) || !themes.existsByCode(w.getTheme())) {
            throw WebsiteAuthorization.notFound();
        }
    }

    private void page(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw WebsiteException.invalid();
        }
    }

    private AccessCodeResponse metadata(AccessCode c) {
        return new AccessCodeResponse(c.getId(), c.getVersion(), c.isTrustedIssuance(), c.isTrustedIssuance() && Boolean.TRUE.equals(c.getIsActive()),
                c.getMaxUses(), c.getUsedCount(), c.getIssuedAt(), c.getValidUntil());
    }

    private void record(Long actor, AccessCode code, String action) {
        audit.saveAndFlush(AuditLog.builder().actor(actor == null ? null : em.getReference(User.class, actor)).action(action)
                .entityType("WEBSITE_ACCESS_CODE").entityId(code.getId()).details("{\"version\":" + code.getVersion() + "}").build());
    }
}
