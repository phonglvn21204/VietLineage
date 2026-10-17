package com.company.project.module.website.support;

import com.company.project.module.website.dto.request.CreateAccessCodeRequest;
import com.company.project.module.website.entity.AccessCode;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.model.LocalGrantReview;
import com.company.project.module.website.model.LocalSharingScope;

import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;

/** Concrete local policy, not an automatically activated production policy bean. */
public final class LocalProtectedSharingPolicy implements WebsiteSharingPolicy, AutoCloseable {
    private final LocalSharingRuntime runtime;
    private final WebsiteSharingClock clock;
    private final Instant startedAt;
    private final Instant deadline;
    private final LocalSharingScope scope;
    private final byte[] key;
    private volatile boolean closed;

    public LocalProtectedSharingPolicy(LocalSharingRuntime runtime, WebsiteSharingClock clock, Instant startedAt,
            Instant deadline, LocalSharingScope scope, byte[] key, byte[] jwtKey, byte[] otpKey) {
        if (runtime == null || clock == null || startedAt == null || deadline == null || scope == null
                || !deadline.isAfter(startedAt) || deadline.isAfter(startedAt.plusSeconds(7 * 86400))
                || key == null || key.length < 32 || jwtKey == null || otpKey == null
                || MessageDigest.isEqual(key, jwtKey) || MessageDigest.isEqual(key, otpKey)) {
            throw WebsiteException.unavailable();
        }
        this.runtime = runtime;
        this.clock = clock;
        this.startedAt = startedAt;
        this.deadline = deadline;
        this.scope = scope;
        this.key = key.clone();
        requireApproved();
        runtime.requireIndependentKey(this.key);
    }

    @Override
    public void requireApproved() {
        Instant now = clock.now();
        if (closed || now.isBefore(startedAt) || !now.isBefore(deadline)) {
            throw WebsiteException.unavailable();
        }
        runtime.requireValid();
    }

    @Override
    public synchronized byte[] limiterSecret() {
        requireApproved();
        return key.clone();
    }

    @Override
    public LocalSharingScope localScope(String slug) {
        requireApproved();
        if (!scope.slug().equals(slug)) {
            throw WebsiteAuthorization.notFound();
        }
        return scope;
    }

    private void reviewed(ClanWebsite website, String title, String description) {
        requireApproved();
        if (!Objects.equals(website.getId(), scope.websiteId()) || !Objects.equals(website.getClan().getId(), scope.clanId())
                || website.getClan().getOwner() == null || !Objects.equals(website.getClan().getOwner().getId(), scope.ownerId())
                || !Objects.equals(website.getSlug(), scope.slug()) || !Objects.equals(title, scope.title())
                || !Objects.equals(description, scope.description()) || !"DEFAULT".equals(website.getTheme())) {
            throw WebsiteException.unavailable();
        }
    }

    @Override
    public void requireAudience(ClanWebsite website, WebsiteVisibility audience, String title, String description) {
        reviewed(website, title, description);
        if (audience != WebsiteVisibility.PROTECTED || website.getVersion() != scope.draftVersion()
                || website.getVisibility() != scope.draftVisibility()) {
            throw WebsiteException.unavailable();
        }
    }

    @Override
    public void requireWebsitePublication(ClanWebsite website) {
        reviewed(website, website.getTitle(), website.getDescription());
        if (website.getVisibility() != WebsiteVisibility.PROTECTED || website.getVersion() != scope.protectedDraftVersion()) {
            throw WebsiteException.unavailable();
        }
    }

    @Override
    public void requirePostPublication(Post post) {
        ClanWebsite website = post.getWebsite();
        reviewed(website, website.getTitle(), website.getDescription());
        boolean approved = scope.posts().stream().anyMatch(p -> p.id() == post.getId() && p.draftVersion() == post.getVersion()
                && Objects.equals(p.slug(), post.getSlug()) && Objects.equals(p.title(), post.getTitle())
                && Objects.equals(p.content(), post.getContent()) && Objects.equals(p.excerpt(), post.getExcerpt()));
        if (!approved || website.getVisibility() != WebsiteVisibility.PROTECTED
                || (website.getVersion() != scope.protectedDraftVersion() && website.getVersion() != scope.publishedVersion())) {
            throw WebsiteException.unavailable();
        }
    }

    @Override
    public void requireCode(ClanWebsite website, Instant now, CreateAccessCodeRequest request) {
        reviewed(website, website.getTitle(), website.getDescription());
        if (website.getVisibility() != WebsiteVisibility.PROTECTED || website.getVersion() != scope.publishedVersion()) {
            throw WebsiteException.unavailable();
        }
        if (request.expiresAt() == null || request.maxUses() != 1 || !request.expiresAt().isAfter(now)
                || request.expiresAt().isAfter(now.plusSeconds(3600)) || request.expiresAt().isAfter(deadline)) {
            throw WebsiteException.invalid();
        }
    }

    @Override
    public void requireExchange(ClanWebsite website, AccessCode code) {
        reviewed(website, website.getTitle(), website.getDescription());
        if (website.getVisibility() != WebsiteVisibility.PROTECTED || website.getVersion() != scope.publishedVersion()
                || code.getIssuedAt() == null || code.getValidUntil() == null || code.getIssuedAt().isBefore(startedAt)
                || !code.getValidUntil().isAfter(code.getIssuedAt()) || code.getValidUntil().isAfter(code.getIssuedAt().plusSeconds(3600))
                || code.getValidUntil().isAfter(deadline) || !Objects.equals(code.getMaxUses(), 1)) {
            throw WebsiteAuthorization.notFound();
        }
    }

    @Override
    public boolean acceptsLocalGrant(LocalGrantReview g) {
        requireApproved();
        return g.codeIssuedAt() != null && g.codeExpiresAt() != null && g.grantIssuedAt() != null && g.grantExpiresAt() != null
                && !g.codeIssuedAt().isBefore(startedAt) && g.codeExpiresAt().isAfter(g.codeIssuedAt())
                && !g.codeExpiresAt().isAfter(g.codeIssuedAt().plusSeconds(3600)) && !g.codeExpiresAt().isAfter(deadline)
                && Objects.equals(g.maxUses(), 1) && !g.grantIssuedAt().isBefore(g.codeIssuedAt())
                && g.grantExpiresAt().isAfter(g.grantIssuedAt()) && !g.grantExpiresAt().isAfter(g.grantIssuedAt().plusSeconds(900))
                && !g.grantExpiresAt().isAfter(g.codeExpiresAt());
    }

    @Override
    public synchronized void close() {
        closed = true;
        Arrays.fill(key, (byte) 0);
        runtime.close();
    }
}
