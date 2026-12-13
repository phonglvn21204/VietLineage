package com.company.project.module.website;

import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.model.LocalSharingScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalSharingScopeDecisionBoundaryTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "CLAN_ID", "WEBSITE_ID", "OWNER_ID", "NEGATIVE_VERSION", "OVERFLOW_VERSION",
            "PUBLIC_VISIBILITY", "NULL_VISIBILITY", "NULL_SLUG", "NULL_TITLE",
            "NULL_DESCRIPTION", "NULL_POSTS", "TOO_MANY_POSTS"
    })
    void invalidReviewedScopeIsRejectedBeforeAnyPublicationDecision(String scenario) {
        long clanId = 1;
        long websiteId = 2;
        long ownerId = 3;
        long draftVersion = 4;
        WebsiteVisibility visibility = WebsiteVisibility.PRIVATE;
        String slug = "reviewed";
        String title = "Reviewed";
        String description = "Description";
        List<LocalSharingScope.PostReview> posts = List.of(post(10, 0, "p"));
        switch (scenario) {
            case "CLAN_ID" -> clanId = 0;
            case "WEBSITE_ID" -> websiteId = 0;
            case "OWNER_ID" -> ownerId = 0;
            case "NEGATIVE_VERSION" -> draftVersion = -1;
            case "OVERFLOW_VERSION" -> draftVersion = Long.MAX_VALUE - 1;
            case "PUBLIC_VISIBILITY" -> visibility = WebsiteVisibility.PUBLIC;
            case "NULL_VISIBILITY" -> visibility = null;
            case "NULL_SLUG" -> slug = null;
            case "NULL_TITLE" -> title = null;
            case "NULL_DESCRIPTION" -> description = null;
            case "NULL_POSTS" -> posts = null;
            case "TOO_MANY_POSTS" -> posts = java.util.stream.LongStream.rangeClosed(1, 17)
                    .mapToObj(i -> post(i, 0, "p-" + i)).toList();
            default -> throw new IllegalArgumentException(scenario);
        }
        long finalClanId = clanId;
        long finalWebsiteId = websiteId;
        long finalOwnerId = ownerId;
        long finalDraftVersion = draftVersion;
        WebsiteVisibility finalVisibility = visibility;
        String finalSlug = slug;
        String finalTitle = title;
        String finalDescription = description;
        List<LocalSharingScope.PostReview> finalPosts = posts;

        assertThatThrownBy(() -> new LocalSharingScope(
                finalClanId, finalWebsiteId, finalOwnerId, finalDraftVersion,
                finalVisibility, finalSlug, finalTitle, finalDescription, finalPosts))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid local sharing review");
    }

    @ParameterizedTest
    @ValueSource(strings = {"DUPLICATE_ID", "DUPLICATE_SLUG"})
    void duplicateReviewedPostsAreRejected(String scenario) {
        var first = post(10, 0, "first");
        var second = scenario.equals("DUPLICATE_ID")
                ? post(10, 1, "second")
                : post(11, 1, "first");

        assertThatThrownBy(() -> new LocalSharingScope(
                1, 2, 3, 4, WebsiteVisibility.PRIVATE,
                "reviewed", "Reviewed", "Description", List.of(first, second)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Duplicate local sharing review");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ID", "NEGATIVE_VERSION", "MAX_VERSION", "NULL_SLUG", "NULL_TITLE", "NULL_CONTENT"
    })
    void invalidPostReviewIsRejected(String scenario) {
        long id = 10;
        long version = 0;
        String slug = "post";
        String title = "Title";
        String content = "Content";
        switch (scenario) {
            case "ID" -> id = 0;
            case "NEGATIVE_VERSION" -> version = -1;
            case "MAX_VERSION" -> version = Long.MAX_VALUE;
            case "NULL_SLUG" -> slug = null;
            case "NULL_TITLE" -> title = null;
            case "NULL_CONTENT" -> content = null;
            default -> throw new IllegalArgumentException(scenario);
        }
        long finalId = id;
        long finalVersion = version;
        String finalSlug = slug;
        String finalTitle = title;
        String finalContent = content;

        assertThatThrownBy(() -> new LocalSharingScope.PostReview(
                finalId, finalVersion, finalSlug, finalTitle, finalContent, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid local post review");
    }

    @Test
    void reviewedVersionsAdvanceExactlyOnceFromPrivateDraftToPublished() {
        var privateScope = new LocalSharingScope(
                1, 2, 3, 7, WebsiteVisibility.PRIVATE,
                "reviewed", "Reviewed", "Description", List.of(post(10, 11, "post")));
        var protectedScope = new LocalSharingScope(
                1, 2, 3, 7, WebsiteVisibility.PROTECTED,
                "reviewed", "Reviewed", "Description", List.of(post(10, 11, "post")));

        assertThat(privateScope.protectedDraftVersion()).isEqualTo(8);
        assertThat(privateScope.publishedVersion()).isEqualTo(9);
        assertThat(protectedScope.protectedDraftVersion()).isEqualTo(7);
        assertThat(protectedScope.publishedVersion()).isEqualTo(8);
        assertThat(privateScope.posts().get(0).publishedVersion()).isEqualTo(12);
    }

    @Test
    void reviewedPostListIsDefensivelyCopied() {
        var mutable = new java.util.ArrayList<LocalSharingScope.PostReview>();
        mutable.add(post(10, 0, "post"));
        var scope = new LocalSharingScope(
                1, 2, 3, 0, WebsiteVisibility.PRIVATE,
                "reviewed", "Reviewed", "Description", mutable);

        mutable.clear();

        assertThat(scope.posts()).hasSize(1);
        assertThatThrownBy(() -> scope.posts().add(post(11, 0, "other")))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private LocalSharingScope.PostReview post(long id, long version, String slug) {
        return new LocalSharingScope.PostReview(id, version, slug, "Title", "Content", null);
    }
}
