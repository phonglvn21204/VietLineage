package com.company.project.module.website.model;

import com.company.project.module.website.enums.WebsiteVisibility;
import java.util.HashSet;
import java.util.List;

/** Operator-reviewed, bounded revisions. Never populated from an HTTP approval flag. */
public record LocalSharingScope(long clanId, long websiteId, long ownerId, long draftVersion,
        WebsiteVisibility draftVisibility, String slug, String title, String description, List<PostReview> posts) {
    public LocalSharingScope {
        if (clanId <= 0 || websiteId <= 0 || ownerId <= 0 || draftVersion < 0 || draftVersion > Long.MAX_VALUE - 2
                || (draftVisibility != WebsiteVisibility.PRIVATE && draftVisibility != WebsiteVisibility.PROTECTED)
                || slug == null || title == null || description == null || posts == null || posts.size() > 16) {
            throw new IllegalArgumentException("Invalid local sharing review");
        }
        posts = List.copyOf(posts);
        var ids = new HashSet<Long>();
        var slugs = new HashSet<String>();
        for (PostReview post : posts) {
            if (!ids.add(post.id()) || !slugs.add(post.slug())) {
                throw new IllegalArgumentException("Duplicate local sharing review");
            }
        }
    }

    public long protectedDraftVersion() {
        return draftVisibility == WebsiteVisibility.PRIVATE ? draftVersion + 1 : draftVersion;
    }

    public long publishedVersion() {
        return protectedDraftVersion() + 1;
    }

    public record PostReview(long id, long draftVersion, String slug, String title, String content, String excerpt) {
        public PostReview {
            if (id <= 0 || draftVersion < 0 || draftVersion == Long.MAX_VALUE
                    || slug == null || title == null || content == null) {
                throw new IllegalArgumentException("Invalid local post review");
            }
        }

        public long publishedVersion() {
            return draftVersion + 1;
        }
    }
}
