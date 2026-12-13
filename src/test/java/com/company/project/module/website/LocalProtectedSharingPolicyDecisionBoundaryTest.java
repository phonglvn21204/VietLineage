package com.company.project.module.website;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.dto.request.CreateAccessCodeRequest;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LocalProtectedSharingPolicyDecisionBoundaryTest {
    private static final Instant START = Instant.parse("2026-12-13T00:00:00Z");
    private LocalSharingRuntime runtime;
    private WebsiteSharingClock clock;
    private LocalSharingScope scope;
    private LocalProtectedSharingPolicy policy;
    private ClanWebsite website;

    @BeforeEach
    void setUp() {
        runtime = mock(LocalSharingRuntime.class);
        clock = mock(WebsiteSharingClock.class);
        when(clock.now()).thenReturn(START.plusSeconds(1));
        scope = new LocalSharingScope(
                10, 20, 30, 4, WebsiteVisibility.PRIVATE,
                "reviewed-site", "Reviewed title", "Reviewed description",
                List.of(new LocalSharingScope.PostReview(
                        40, 7, "reviewed-post", "Reviewed post", "Reviewed content", "Reviewed excerpt")));
        policy = policy(scope, START, START.plusSeconds(7200));
        website = website(scope);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "NULL_RUNTIME", "NULL_CLOCK", "NULL_START", "NULL_DEADLINE", "NULL_SCOPE",
            "DEADLINE_EQUAL", "DEADLINE_TOO_LONG", "SHORT_KEY", "NULL_JWT", "NULL_OTP",
            "KEY_EQUALS_JWT", "KEY_EQUALS_OTP"
    })
    void constructorRejectsUnattestedOrKeyAliasedRuns(String scenario) {
        byte[] key = key((byte) 1);
        byte[] jwt = key((byte) 2);
        byte[] otp = key((byte) 3);
        LocalSharingRuntime selectedRuntime = runtime;
        WebsiteSharingClock selectedClock = clock;
        Instant start = START;
        Instant deadline = START.plusSeconds(60);
        LocalSharingScope selectedScope = scope;
        switch (scenario) {
            case "NULL_RUNTIME" -> selectedRuntime = null;
            case "NULL_CLOCK" -> selectedClock = null;
            case "NULL_START" -> start = null;
            case "NULL_DEADLINE" -> deadline = null;
            case "NULL_SCOPE" -> selectedScope = null;
            case "DEADLINE_EQUAL" -> deadline = START;
            case "DEADLINE_TOO_LONG" -> deadline = START.plusSeconds(7 * 86400L + 1);
            case "SHORT_KEY" -> key = new byte[31];
            case "NULL_JWT" -> jwt = null;
            case "NULL_OTP" -> otp = null;
            case "KEY_EQUALS_JWT" -> jwt = key.clone();
            case "KEY_EQUALS_OTP" -> otp = key.clone();
            default -> throw new IllegalArgumentException(scenario);
        }
        LocalSharingRuntime finalRuntime = selectedRuntime;
        WebsiteSharingClock finalClock = selectedClock;
        Instant finalStart = start;
        Instant finalDeadline = deadline;
        LocalSharingScope finalScope = selectedScope;
        byte[] finalKey = key;
        byte[] finalJwt = jwt;
        byte[] finalOtp = otp;

        assertThatThrownBy(() -> new LocalProtectedSharingPolicy(
                finalRuntime, finalClock, finalStart, finalDeadline, finalScope,
                finalKey, finalJwt, finalOtp))
                .isInstanceOf(WebsiteException.class)
                .extracting("errorCode")
                .isEqualTo("WEBSITE_SHARING_UNAVAILABLE");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "WEBSITE_ID", "CLAN_ID", "OWNER_MISSING", "OWNER_ID", "SLUG",
            "TITLE", "DESCRIPTION", "THEME"
    })
    void reviewedWebsiteIdentityMustMatchEveryReviewedField(String scenario) {
        switch (scenario) {
            case "WEBSITE_ID" -> website.setId(999L);
            case "CLAN_ID" -> website.setClan(Clan.builder().id(999L).owner(User.builder().id(30L).build()).build());
            case "OWNER_MISSING" -> website.getClan().setOwner(null);
            case "OWNER_ID" -> website.getClan().setOwner(User.builder().id(999L).build());
            case "SLUG" -> website.setSlug("changed");
            case "TITLE" -> website.setTitle("changed");
            case "DESCRIPTION" -> website.setDescription("changed");
            case "THEME" -> website.setTheme("FOREIGN");
            default -> throw new IllegalArgumentException(scenario);
        }

        assertThatThrownBy(() -> policy.requireAudience(
                website, WebsiteVisibility.PROTECTED, website.getTitle(), website.getDescription()))
                .isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"WRONG_AUDIENCE", "WRONG_VERSION", "WRONG_DRAFT_VISIBILITY"})
    void audiencePublicationRequiresExactReviewedDraft(String scenario) {
        WebsiteVisibility requested = WebsiteVisibility.PROTECTED;
        if (scenario.equals("WRONG_AUDIENCE")) {
            requested = WebsiteVisibility.PUBLIC;
        } else if (scenario.equals("WRONG_VERSION")) {
            website.setVersion(scope.draftVersion() + 1);
        } else {
            website.setVisibility(WebsiteVisibility.PROTECTED);
        }
        WebsiteVisibility finalRequested = requested;

        assertThatThrownBy(() -> policy.requireAudience(
                website, finalRequested, scope.title(), scope.description()))
                .isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "POST_ID", "POST_VERSION", "POST_SLUG", "POST_TITLE", "POST_CONTENT", "POST_EXCERPT",
            "WEBSITE_VISIBILITY", "WEBSITE_VERSION"
    })
    void postPublicationRequiresExactReviewedPostAndWebsiteRevision(String scenario) {
        website.setVisibility(WebsiteVisibility.PROTECTED);
        website.setVersion(scope.protectedDraftVersion());
        Post post = Post.builder()
                .id(40L).website(website).version(7)
                .slug("reviewed-post").title("Reviewed post")
                .content("Reviewed content").excerpt("Reviewed excerpt")
                .build();
        switch (scenario) {
            case "POST_ID" -> post.setId(41L);
            case "POST_VERSION" -> post.setVersion(8);
            case "POST_SLUG" -> post.setSlug("changed");
            case "POST_TITLE" -> post.setTitle("changed");
            case "POST_CONTENT" -> post.setContent("changed");
            case "POST_EXCERPT" -> post.setExcerpt("changed");
            case "WEBSITE_VISIBILITY" -> website.setVisibility(WebsiteVisibility.PRIVATE);
            case "WEBSITE_VERSION" -> website.setVersion(scope.publishedVersion() + 1);
            default -> throw new IllegalArgumentException(scenario);
        }

        assertThatThrownBy(() -> policy.requirePostPublication(post))
                .isInstanceOf(WebsiteException.class);
    }

    @Test
    void postPublicationAllowsBothProtectedDraftAndPublishedWebsiteRevisions() {
        website.setVisibility(WebsiteVisibility.PROTECTED);
        Post post = Post.builder()
                .id(40L).website(website).version(7)
                .slug("reviewed-post").title("Reviewed post")
                .content("Reviewed content").excerpt("Reviewed excerpt")
                .build();

        website.setVersion(scope.protectedDraftVersion());
        policy.requirePostPublication(post);
        website.setVersion(scope.publishedVersion());
        policy.requirePostPublication(post);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "NULL_EXPIRY", "MULTIPLE_USES", "NOT_AFTER_NOW", "OVER_ONE_HOUR", "AFTER_DEADLINE"
    })
    void accessCodeIssuanceRejectsEveryLifetimeOrUseLimitViolation(String scenario) {
        website.setVisibility(WebsiteVisibility.PROTECTED);
        website.setVersion(scope.publishedVersion());
        Instant now = START.plusSeconds(100);
        Instant expires = now.plusSeconds(60);
        int maxUses = 1;
        switch (scenario) {
            case "NULL_EXPIRY" -> expires = null;
            case "MULTIPLE_USES" -> maxUses = 2;
            case "NOT_AFTER_NOW" -> expires = now;
            case "OVER_ONE_HOUR" -> expires = now.plusSeconds(3601);
            case "AFTER_DEADLINE" -> {
                now = START.plusSeconds(7100);
                expires = START.plusSeconds(7201);
            }
            default -> throw new IllegalArgumentException(scenario);
        }
        CreateAccessCodeRequest request = new CreateAccessCodeRequest(expires, maxUses);
        Instant issuedAt = now;

        assertThatThrownBy(() -> policy.requireCode(website, issuedAt, request))
                .isInstanceOf(WebsiteException.class)
                .extracting("errorCode")
                .isEqualTo("WEBSITE_INVALID_REQUEST");
    }

    @Test
    void accessCodeBoundaryAtOneHourAndDeadlineIsAllowed() {
        website.setVisibility(WebsiteVisibility.PROTECTED);
        website.setVersion(scope.publishedVersion());
        Instant now = START.plusSeconds(3600);

        policy.requireCode(website, now, new CreateAccessCodeRequest(START.plusSeconds(7200), 1));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "NULL_ISSUED", "NULL_VALID", "ISSUED_BEFORE_START", "VALID_NOT_AFTER_ISSUED",
            "VALID_OVER_ONE_HOUR", "VALID_AFTER_DEADLINE", "MULTIPLE_USES"
    })
    void exchangeRejectsUntrustedStoredCodeMetadata(String scenario) {
        website.setVisibility(WebsiteVisibility.PROTECTED);
        website.setVersion(scope.publishedVersion());
        Instant issued = START.plusSeconds(10);
        Instant valid = issued.plusSeconds(60);
        Integer maxUses = 1;
        switch (scenario) {
            case "NULL_ISSUED" -> issued = null;
            case "NULL_VALID" -> valid = null;
            case "ISSUED_BEFORE_START" -> issued = START.minusSeconds(1);
            case "VALID_NOT_AFTER_ISSUED" -> valid = issued;
            case "VALID_OVER_ONE_HOUR" -> valid = issued.plusSeconds(3601);
            case "VALID_AFTER_DEADLINE" -> {
                issued = START.plusSeconds(7100);
                valid = START.plusSeconds(7201);
            }
            case "MULTIPLE_USES" -> maxUses = 2;
            default -> throw new IllegalArgumentException(scenario);
        }
        AccessCode code = AccessCode.builder().issuedAt(issued).validUntil(valid).maxUses(maxUses).build();

        assertThatThrownBy(() -> policy.requireExchange(website, code))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "NULL_CODE_ISSUED", "NULL_CODE_EXPIRES", "NULL_GRANT_ISSUED", "NULL_GRANT_EXPIRES",
            "CODE_BEFORE_START", "CODE_NOT_FORWARD", "CODE_OVER_HOUR", "CODE_AFTER_DEADLINE",
            "MULTIPLE_USES", "GRANT_BEFORE_CODE", "GRANT_NOT_FORWARD", "GRANT_OVER_15_MINUTES",
            "GRANT_AFTER_CODE"
    })
    void localGrantTruthTableRejectsEachBoundaryViolation(String scenario) {
        Instant codeIssued = START.plusSeconds(10);
        Instant codeExpires = codeIssued.plusSeconds(600);
        Integer maxUses = 1;
        Instant grantIssued = codeIssued.plusSeconds(1);
        Instant grantExpires = grantIssued.plusSeconds(300);
        switch (scenario) {
            case "NULL_CODE_ISSUED" -> codeIssued = null;
            case "NULL_CODE_EXPIRES" -> codeExpires = null;
            case "NULL_GRANT_ISSUED" -> grantIssued = null;
            case "NULL_GRANT_EXPIRES" -> grantExpires = null;
            case "CODE_BEFORE_START" -> codeIssued = START.minusSeconds(1);
            case "CODE_NOT_FORWARD" -> codeExpires = codeIssued;
            case "CODE_OVER_HOUR" -> codeExpires = codeIssued.plusSeconds(3601);
            case "CODE_AFTER_DEADLINE" -> {
                codeIssued = START.plusSeconds(7100);
                codeExpires = START.plusSeconds(7201);
                grantIssued = codeIssued.plusSeconds(1);
                grantExpires = grantIssued.plusSeconds(60);
            }
            case "MULTIPLE_USES" -> maxUses = 2;
            case "GRANT_BEFORE_CODE" -> grantIssued = codeIssued.minusSeconds(1);
            case "GRANT_NOT_FORWARD" -> grantExpires = grantIssued;
            case "GRANT_OVER_15_MINUTES" -> grantExpires = grantIssued.plusSeconds(901);
            case "GRANT_AFTER_CODE" -> grantExpires = codeExpires.plusSeconds(1);
            default -> throw new IllegalArgumentException(scenario);
        }

        assertThat(policy.acceptsLocalGrant(new LocalGrantReview(
                codeIssued, codeExpires, maxUses, grantIssued, grantExpires))).isFalse();
    }

    @Test
    void exactLocalGrantBoundariesRemainAccepted() {
        Instant codeIssued = START.plusSeconds(10);
        Instant codeExpires = codeIssued.plusSeconds(3600);
        Instant grantIssued = codeIssued;
        Instant grantExpires = grantIssued.plusSeconds(900);

        assertThat(policy.acceptsLocalGrant(new LocalGrantReview(
                codeIssued, codeExpires, 1, grantIssued, grantExpires))).isTrue();
    }

    private LocalProtectedSharingPolicy policy(
            LocalSharingScope selectedScope, Instant start, Instant deadline) {
        return new LocalProtectedSharingPolicy(
                runtime, clock, start, deadline, selectedScope,
                key((byte) 1), key((byte) 2), key((byte) 3));
    }

    private ClanWebsite website(LocalSharingScope selectedScope) {
        return ClanWebsite.builder()
                .id(selectedScope.websiteId())
                .clan(Clan.builder()
                        .id(selectedScope.clanId())
                        .owner(User.builder().id(selectedScope.ownerId()).build())
                        .build())
                .slug(selectedScope.slug())
                .title(selectedScope.title())
                .description(selectedScope.description())
                .theme("DEFAULT")
                .version(selectedScope.draftVersion())
                .visibility(selectedScope.draftVisibility())
                .build();
    }

    private byte[] key(byte marker) {
        byte[] value = new byte[32];
        value[0] = marker;
        return value;
    }
}
