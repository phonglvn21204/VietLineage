package com.company.project.module.website.repository;

import com.company.project.common.response.PageResponse;
import com.company.project.module.website.dto.response.PostContentResponse;
import com.company.project.module.website.dto.response.PostSummaryResponse;
import com.company.project.module.website.dto.response.WebsiteContentResponse;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.model.LocalGrantReview;
import com.company.project.module.website.model.LocalSharingScope;
import com.company.project.module.website.support.WebsiteAuthorization;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class LocalSharingReads {
    private final EntityManager em;

    private static final String SITE = " from ClanWebsite w join w.clan c join c.owner o where ";
    private static final String SCOPE = " and w.visibility=com.company.project.module.website.enums.WebsiteVisibility.PROTECTED"
            + " and w.id=:localWebsiteId and c.id=:localClanId and o.id=:localOwnerId and w.version=:localWebsiteVersion"
            + " and w.slug=:localSlug and w.title=:localTitle and w.description=:localDescription";

    public WebsiteContentResponse site(LocalSharingScope scope, String digest, Instant now, WebsiteSharingPolicy policy) {
        var grant = em.createQuery("select new com.company.project.module.website.model.LocalGrantReview("
                + "ac.issuedAt,ac.validUntil,ac.maxUses,g.issuedAt,g.expiresAt) from WebsiteAccessGrant g, AccessCode ac"
                + " where g.websiteId=:id and ac.website.id=:id and g.accessCodeId=ac.id and g.tokenDigest=:digest", LocalGrantReview.class)
                .setParameter("id", scope.websiteId()).setParameter("digest", digest).getResultStream().findFirst();
        if (grant.isEmpty() || !policy.acceptsLocalGrant(grant.get())) {
            throw WebsiteAuthorization.notFound();
        }
        return siteQuery("select new com.company.project.module.website.dto.response.WebsiteContentResponse("
                + "w.slug,w.title,w.description,w.theme)" + SITE + ClanWebsiteRepository.GUEST + SCOPE,
                WebsiteContentResponse.class, scope, digest, now).getResultStream().findFirst().orElseThrow(WebsiteAuthorization::notFound);
    }

    public PostContentResponse post(LocalSharingScope scope, String digest, Instant now, String slug, WebsiteSharingPolicy policy) {
        site(scope, digest, now, policy);
        return postQuery("select new com.company.project.module.website.dto.response.PostContentResponse("
                + "p.slug,p.title,p.content,p.excerpt,p.publishedAt)", PostContentResponse.class, scope, digest, now)
                .setParameter("postSlug", slug).getResultStream().findFirst().orElseThrow(WebsiteAuthorization::notFound);
    }

    public Post postEntity(LocalSharingScope scope, String digest, Instant now, String slug, WebsiteSharingPolicy policy) {
        site(scope, digest, now, policy);
        return postQuery("select p", Post.class, scope, digest, now)
                .setParameter("postSlug", slug).getResultStream().findFirst().orElseThrow(WebsiteAuthorization::notFound);
    }

    public PageResponse<PostSummaryResponse> posts(LocalSharingScope scope, String digest, Instant now,
            int page, int size, WebsiteSharingPolicy policy) {
        site(scope, digest, now, policy);
        if (scope.posts().isEmpty()) {
            return PageResponse.from(new PageImpl<PostSummaryResponse>(List.of(), PageRequest.of(page, size), 0));
        }
        String where = PostRepository.JOIN + "where " + ClanWebsiteRepository.GUEST + PostRepository.PUBLISHED + SCOPE + postsPredicate(scope);
        long count = bindPosts(siteQuery("select count(p.id)" + where, Long.class, scope, digest, now), scope).getSingleResult();
        var content = bindPosts(siteQuery("select new com.company.project.module.website.dto.response.PostSummaryResponse("
                + "p.slug,p.title,p.excerpt,p.publishedAt)" + where + " order by p.publishedAt desc,p.id desc",
                PostSummaryResponse.class, scope, digest, now), scope).setFirstResult(Math.toIntExact((long) page * size))
                .setMaxResults(size).getResultList();
        return PageResponse.from(new PageImpl<>(content, PageRequest.of(page, size), count));
    }

    private <T> TypedQuery<T> postQuery(String projection, Class<T> type, LocalSharingScope scope, String digest, Instant now) {
        if (scope.posts().isEmpty()) {
            throw WebsiteAuthorization.notFound();
        }
        return bindPosts(siteQuery(projection + PostRepository.JOIN + "where " + ClanWebsiteRepository.GUEST
                + PostRepository.PUBLISHED + SCOPE + postsPredicate(scope) + " and p.slug=:postSlug", type, scope, digest, now), scope);
    }

    // Only bounded numeric parameter names are generated; review values are always bound.
    private String postsPredicate(LocalSharingScope scope) {
        var parts = new ArrayList<String>();
        for (int i = 0; i < scope.posts().size(); i++) {
            parts.add("(p.id=:id" + i + " and p.version=:version" + i + " and p.slug=:slug" + i
                    + " and p.title=:title" + i + " and p.content=:content" + i
                    + (scope.posts().get(i).excerpt() == null ? " and p.excerpt is null)" : " and p.excerpt=:excerpt" + i + ")"));
        }
        return " and (" + String.join(" or ", parts) + ")";
    }

    private <T> TypedQuery<T> bindPosts(TypedQuery<T> query, LocalSharingScope scope) {
        for (int i = 0; i < scope.posts().size(); i++) {
            var p = scope.posts().get(i);
            query.setParameter("id" + i, p.id()).setParameter("version" + i, p.publishedVersion())
                    .setParameter("slug" + i, p.slug()).setParameter("title" + i, p.title()).setParameter("content" + i, p.content());
            if (p.excerpt() != null) {
                query.setParameter("excerpt" + i, p.excerpt());
            }
        }
        return query;
    }

    private <T> TypedQuery<T> siteQuery(String jpql, Class<T> type, LocalSharingScope scope, String digest, Instant now) {
        return em.createQuery(jpql, type).setParameter("websiteSlug", scope.slug()).setParameter("digest", digest).setParameter("now", now)
                .setParameter("publicDisabled", true)
                .setParameter("localWebsiteId", scope.websiteId()).setParameter("localClanId", scope.clanId()).setParameter("localOwnerId", scope.ownerId())
                .setParameter("localWebsiteVersion", scope.publishedVersion()).setParameter("localSlug", scope.slug())
                .setParameter("localTitle", scope.title()).setParameter("localDescription", scope.description());
    }
}
