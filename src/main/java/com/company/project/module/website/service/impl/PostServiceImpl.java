package com.company.project.module.website.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.dto.request.CreatePostRequest;
import com.company.project.module.website.dto.request.PostBlockInput;
import com.company.project.module.website.dto.request.UpdatePostRequest;
import com.company.project.module.website.dto.request.WebsiteCommandRequest;
import com.company.project.module.website.dto.response.PostContentResponse;
import com.company.project.module.website.dto.response.PostManagementResponse;
import com.company.project.module.website.dto.response.PostManagementSummaryResponse;
import com.company.project.module.website.dto.response.PostSummaryResponse;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.enums.PostStatus;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.PostRepository;
import com.company.project.module.website.service.PostService;
import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.PostMediaSupport;
import com.company.project.module.website.support.WebsiteAuthorization;
import com.company.project.module.website.support.WebsiteInput;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class PostServiceImpl implements PostService {
    private final ClanWebsiteRepository websites;
    private final PostRepository posts;
    private final WebsiteAuthorization authority;
    private final AuditLogRepository audit;
    private final PostMediaSupport mediaSupport;
    private final EntityManager em;
    private final WebsiteSharingPolicy sharingPolicy;

    @Override
    @Transactional
    public PostManagementResponse create(Long userId, Long clanId, CreatePostRequest request) {
        ClanWebsite website = website(userId, clanId, true);
        MediaAsset coverAsset = mediaSupport.resolveCover(website, request.coverAssetId());
        String blocksJson = mediaSupport.serializeAndValidateBlocks(website, request.blocks());
        Post post = posts.saveAndFlush(Post.builder()
                .website(website)
                .author(em.getReference(User.class, userId))
                .slug(request.slug())
                .title(request.title())
                .content(request.content())
                .excerpt(request.excerpt())
                .coverAsset(coverAsset)
                .contentBlocksJson(blocksJson)
                .status(PostStatus.DRAFT)
                .build());
        mediaSupport.syncPostAssets(post, coverAsset, request.blocks());
        record(userId, post, "POST_CREATE");
        return mediaSupport.toManagementResponse(post);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<PostManagementSummaryResponse> list(Long userId, Long clanId, int page, int size, PostStatus status) {
        validatePage(page, size);
        if (status == PostStatus.DELETED) {
            throw WebsiteException.invalid();
        }
        return PageResponse.from(posts.managed(website(userId, clanId, false).getId(), status, PageRequest.of(page, size)));
    }

    @Override
    public PostManagementResponse detail(Long userId, Long clanId, Long id) {
        ClanWebsite website = website(userId, clanId, false);
        return mediaSupport.toManagementResponse(current(id, website.getId(), false));
    }

    @Override
    @Transactional
    public PostManagementResponse update(Long userId, Long clanId, Long id, UpdatePostRequest request) {
        Post post = locked(userId, clanId, id, request.version());
        editable(post);
        String title = request.title() == null ? post.getTitle() : request.title();
        String excerpt = request.excerptProvided() ? request.excerpt() : post.getExcerpt();
        MediaAsset coverAsset = request.coverAssetIdProvided()
                ? mediaSupport.resolveCover(post.getWebsite(), request.coverAssetId())
                : post.getCoverAsset();
        List<PostBlockInput> nextBlocks = request.blocksProvided()
                ? request.blocks()
                : mediaSupport.parseStoredBlocks(post.getContentBlocksJson());
        String nextBlocksJson = request.blocksProvided()
                ? mediaSupport.serializeAndValidateBlocks(post.getWebsite(), request.blocks())
                : post.getContentBlocksJson();
        String content;
        if (request.content() != null) {
            content = request.content();
        } else if (request.blocksProvided() && request.blocks() != null) {
            content = PostInput.deriveContent(title, null, request.blocks());
        } else {
            content = post.getContent();
        }
        WebsiteInput.text(title, 255);
        WebsiteInput.text(content, 50000);
        PostInput.excerpt(excerpt);
        Long existingCoverId = post.getCoverAsset() == null ? null : post.getCoverAsset().getId();
        Long nextCoverId = coverAsset == null ? null : coverAsset.getId();
        if (Objects.equals(title, post.getTitle())
                && Objects.equals(content, post.getContent())
                && Objects.equals(excerpt, post.getExcerpt())
                && Objects.equals(existingCoverId, nextCoverId)
                && Objects.equals(nextBlocksJson, post.getContentBlocksJson())) {
            throw WebsiteException.invalid();
        }
        post.setTitle(title);
        post.setContent(content);
        post.setExcerpt(excerpt);
        post.setCoverAsset(coverAsset);
        post.setContentBlocksJson(nextBlocksJson);
        post.setStatus(PostStatus.DRAFT);
        posts.flush();
        mediaSupport.syncPostAssets(post, coverAsset, nextBlocks);
        record(userId, post, "POST_UPDATE");
        return mediaSupport.toManagementResponse(post);
    }

    @Override
    @Transactional
    public PostManagementResponse publish(Long userId, Long clanId, Long id, WebsiteCommandRequest request) {
        if (!request.audienceDisclosureAcknowledged()) {
            throw WebsiteException.invalid();
        }
        Post post = locked(userId, clanId, id, request.version());
        editable(post);
        if (post.getWebsite().getVisibility() != WebsiteVisibility.PRIVATE) {
            sharingPolicy.requireApproved();
            sharingPolicy.requirePostPublication(post);
        }
        WebsiteInput.slug(post.getSlug(), 100);
        WebsiteInput.text(post.getTitle(), 255);
        WebsiteInput.text(post.getContent(), 50000);
        PostInput.excerpt(post.getExcerpt());
        mediaSupport.verifyAssetsForPublish(post);
        post.setStatus(PostStatus.PUBLISHED);
        post.setPublishedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        post.setPublishedOwnerId(userId);
        post.setPublishedAudienceEpoch(post.getWebsite().getAudienceEpoch());
        post.setPublishedVersion(Math.addExact(post.getVersion(), 1));
        return saved(userId, post, "POST_PUBLISH");
    }

    @Override
    @Transactional
    public PostManagementResponse hide(Long userId, Long clanId, Long id, WebsiteCommandRequest request) {
        Post post = locked(userId, clanId, id, request.version());
        if (post.getStatus() != PostStatus.PUBLISHED) {
            throw WebsiteException.state();
        }
        post.setStatus(PostStatus.HIDDEN);
        return saved(userId, post, "POST_HIDE");
    }

    @Override
    @Transactional
    public void delete(Long userId, Long clanId, Long id, long version) {
        Post post = locked(userId, clanId, id, version);
        editable(post);
        post.setStatus(PostStatus.DELETED);
        saved(userId, post, "POST_DELETE");
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<PostSummaryResponse> contentList(Long userId, Long clanId, int page, int size) {
        validatePage(page, size);
        readableWebsite(userId, clanId);
        return PageResponse.from(posts.readable(clanId, userId, PageRequest.of(page, size)));
    }

    @Override
    public PostContentResponse content(Long userId, Long clanId, String slug) {
        authority.caller(userId);
        return mediaSupport.toContentResponse(
                posts.readableDetail(clanId, userId, slug).orElseThrow(WebsiteAuthorization::notFound));
    }

    private void readableWebsite(Long userId, Long clanId) {
        authority.caller(userId);
        websites.readable(clanId, userId).orElseThrow(WebsiteAuthorization::notFound);
    }

    private ClanWebsite website(Long userId, Long clanId, boolean write) {
        authority.contentManager(userId, clanId, write);
        if (!write) {
            return websites.findByClanId(clanId).orElseThrow(WebsiteAuthorization::notFound);
        }
        Long id = websites.lockId(clanId).orElseThrow(WebsiteAuthorization::notFound);
        ClanWebsite website = websites.findById(id).orElseThrow(WebsiteAuthorization::notFound);
        em.refresh(website);
        return website;
    }

    private Post locked(Long userId, Long clanId, Long id, long version) {
        if (version < 0) {
            throw WebsiteException.invalid();
        }
        Post post = current(id, website(userId, clanId, true).getId(), true);
        if (post.getVersion() != version) {
            throw WebsiteException.version();
        }
        return post;
    }

    private Post current(Long id, Long websiteId, boolean write) {
        if (id == null || id <= 0) {
            throw WebsiteAuthorization.notFound();
        }
        if (write) {
            posts.lockId(id, websiteId).orElseThrow(WebsiteAuthorization::notFound);
        }
        Post post = posts.findByIdAndWebsiteId(id, websiteId).orElseThrow(WebsiteAuthorization::notFound);
        if (write) {
            em.refresh(post);
        }
        if (post.getStatus() == PostStatus.DELETED) {
            throw WebsiteAuthorization.notFound();
        }
        return post;
    }

    private void editable(Post post) {
        if (post.getStatus() != PostStatus.DRAFT && post.getStatus() != PostStatus.HIDDEN) {
            throw WebsiteException.state();
        }
    }

    private void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw WebsiteException.invalid();
        }
    }

    private PostManagementResponse saved(Long actor, Post post, String action) {
        posts.flush();
        record(actor, post, action);
        return mediaSupport.toManagementResponse(post);
    }

    private void record(Long actor, Post post, String action) {
        audit.saveAndFlush(AuditLog.builder().actor(em.getReference(User.class, actor)).action(action).entityType("POST")
                .entityId(post.getId()).details("{\"version\":" + post.getVersion() + "}").build());
    }
}
