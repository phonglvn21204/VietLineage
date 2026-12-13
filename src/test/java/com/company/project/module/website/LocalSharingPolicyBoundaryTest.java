package com.company.project.module.website;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.entity.AccessCode;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.model.LocalGrantReview;
import com.company.project.module.website.model.LocalSharingScope;
import com.company.project.module.website.support.LocalProtectedSharingPolicy;
import com.company.project.module.website.support.LocalSharingRuntime;
import com.company.project.module.website.support.WebsiteSharingClock;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Local authorization decisions only; mocked runtime does not certify native deployment. */
class LocalSharingPolicyBoundaryTest {
    private final Instant now = Instant.parse("2026-12-01T00:00:00Z");
    private final Instant deadline = now.plusSeconds(86400);
    private final LocalSharingRuntime runtime = mock(LocalSharingRuntime.class);
    private final WebsiteSharingClock clock = mock(WebsiteSharingClock.class);
    private LocalSharingScope scope;
    private LocalProtectedSharingPolicy policy;
    private ClanWebsite website;

    @BeforeEach
    void setup() {
        when(clock.now()).thenReturn(now);
        scope = new LocalSharingScope(1, 2, 3, 0, WebsiteVisibility.PRIVATE, "reviewed", "Title", "Description",
                List.of(new LocalSharingScope.PostReview(4, 0, "article", "Article", "Reviewed content", null)));
        byte[] key = new byte[32];
        key[0] = 1;
        policy = new LocalProtectedSharingPolicy(runtime, clock, now, deadline, scope, key, new byte[32], new byte[48]);
        website = ClanWebsite.builder().id(2L).clan(Clan.builder().id(1L).owner(User.builder().id(3L).build()).build())
                .slug("reviewed").title("Title").description("Description").theme("DEFAULT")
                .visibility(WebsiteVisibility.PROTECTED).version(1).build();
    }

    @AfterEach
    void closeLocalCapability() {
        policy.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"website", "clan", "owner", "owner-absent", "slug", "title", "description", "theme"})
    void publicationIsBoundToEveryReviewedScopeAndContentField(String changed) {
        switch (changed) {
            case "website" -> website.setId(99L);
            case "clan" -> website.getClan().setId(99L);
            case "owner" -> website.getClan().setOwner(User.builder().id(99L).build());
            case "owner-absent" -> website.getClan().setOwner(null);
            case "slug" -> website.setSlug("other");
            case "title" -> website.setTitle("Unreviewed");
            case "description" -> website.setDescription(null);
            case "theme" -> website.setTheme("CUSTOM");
            default -> throw new IllegalArgumentException(changed);
        }
        assertThatThrownBy(() -> policy.requireWebsitePublication(website)).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "version", "slug", "title", "body", "excerpt", "audience", "website-version"})
    void postPublicationCannotReuseApprovalForADifferentRevision(String changed) {
        Post post = Post.builder().id(4L).version(0).website(website).slug("article").title("Article")
                .content("Reviewed content").build();
        switch (changed) {
            case "id" -> post.setId(99L);
            case "version" -> post.setVersion(1);
            case "slug" -> post.setSlug("other");
            case "title" -> post.setTitle("Other");
            case "body" -> post.setContent("Unreviewed content");
            case "excerpt" -> post.setExcerpt("Unreviewed excerpt");
            case "audience" -> website.setVisibility(WebsiteVisibility.PUBLIC);
            case "website-version" -> website.setVersion(3);
            default -> throw new IllegalArgumentException(changed);
        }
        assertThatThrownBy(() -> policy.requirePostPublication(post)).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-start", "no-expiry", "old-start", "empty-window", "overlong", "past-deadline", "no-limit", "multi-use", "wrong-audience", "wrong-version"})
    void exchangeRejectsCodesOutsideTheReviewedLifetimeAndUseLimit(String invalid) {
        website.setVersion(2);
        var code = AccessCode.builder().issuedAt(now).validUntil(now.plusSeconds(3600)).maxUses(1).build();
        switch (invalid) {
            case "no-start" -> code.setIssuedAt(null);
            case "no-expiry" -> code.setValidUntil(null);
            case "old-start" -> code.setIssuedAt(now.minusSeconds(1));
            case "empty-window" -> code.setValidUntil(now);
            case "overlong" -> code.setValidUntil(now.plusSeconds(3601));
            case "past-deadline" -> {
                code.setIssuedAt(deadline.minusSeconds(60));
                code.setValidUntil(deadline.plusSeconds(1));
            }
            case "no-limit" -> code.setMaxUses(null);
            case "multi-use" -> code.setMaxUses(2);
            case "wrong-audience" -> website.setVisibility(WebsiteVisibility.PRIVATE);
            case "wrong-version" -> website.setVersion(1);
            default -> throw new IllegalArgumentException(invalid);
        }
        assertThatThrownBy(() -> policy.requireExchange(website, code)).isInstanceOf(ResourceNotFoundException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-code-start", "no-code-expiry", "no-grant-start", "no-grant-expiry", "old-code",
            "empty-code", "overlong-code", "past-deadline", "unbounded-uses", "early-grant", "empty-grant", "overlong-grant", "grant-outlives-code"})
    void everyGrantMustFitInsideItsOriginalCodeAndTheShortLocalWindow(String invalid) {
        Instant codeStart = now, codeEnd = now.plusSeconds(3600), grantStart = now, grantEnd = now.plusSeconds(900);
        Integer maxUses = 1;
        switch (invalid) {
            case "no-code-start" -> codeStart = null;
            case "no-code-expiry" -> codeEnd = null;
            case "no-grant-start" -> grantStart = null;
            case "no-grant-expiry" -> grantEnd = null;
            case "old-code" -> codeStart = now.minusSeconds(1);
            case "empty-code" -> codeEnd = now;
            case "overlong-code" -> codeEnd = now.plusSeconds(3601);
            case "past-deadline" -> {
                codeStart = deadline.minusSeconds(60);
                codeEnd = deadline.plusSeconds(1);
            }
            case "unbounded-uses" -> maxUses = null;
            case "early-grant" -> grantStart = now.minusSeconds(1);
            case "empty-grant" -> grantEnd = now;
            case "overlong-grant" -> grantEnd = now.plusSeconds(901);
            case "grant-outlives-code" -> codeEnd = now.plusSeconds(899);
            default -> throw new IllegalArgumentException(invalid);
        }
        assertThat(policy.acceptsLocalGrant(new LocalGrantReview(codeStart, codeEnd, maxUses, grantStart, grantEnd))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 899, 900})
    void aGrantAtTheAllowedBoundaryCanBeUsed(long lifetime) {
        assertThat(policy.acceptsLocalGrant(new LocalGrantReview(now, now.plusSeconds(lifetime), 1,
                now, now.plusSeconds(lifetime)))).isTrue();
        website.setVersion(2);
        assertThatCode(() -> policy.requireExchange(website, AccessCode.builder().issuedAt(now)
                .validUntil(now.plusSeconds(lifetime)).maxUses(1).build())).doesNotThrowAnyException();
    }
}
