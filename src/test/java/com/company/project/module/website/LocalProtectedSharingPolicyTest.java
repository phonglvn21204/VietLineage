package com.company.project.module.website;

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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LocalProtectedSharingPolicyTest {
    private final Instant now = Instant.parse("2026-10-13T00:00:00Z");
    private LocalSharingRuntime runtime;
    private WebsiteSharingClock clock;
    private LocalSharingScope review;
    private LocalProtectedSharingPolicy policy;
    private ClanWebsite website;

    @BeforeEach
    void setup() {
        runtime = mock(LocalSharingRuntime.class);
        clock = mock(WebsiteSharingClock.class);
        when(clock.now()).thenReturn(now);
        review = new LocalSharingScope(2, 3, 1, 0, WebsiteVisibility.PRIVATE, "synthetic-local", "Synthetic", "Reviewed",
                List.of(new LocalSharingScope.PostReview(4, 0, "article", "Synthetic article", "Reviewed body", null)));
        byte[] key = new byte[32];
        key[0] = 1;
        policy = new LocalProtectedSharingPolicy(runtime, clock, now, now.plusSeconds(604800), review, key, new byte[32], new byte[48]);
        website = ClanWebsite.builder().id(3L).clan(Clan.builder().id(2L).owner(User.builder().id(1L).build()).build())
                .slug(review.slug()).title(review.title()).description(review.description()).theme("DEFAULT").version(0)
                .visibility(WebsiteVisibility.PRIVATE).build();
    }

    @Test
    void reviewedPublicationHasExplicitRevisionAndIndependentKey() {
        policy.requireAudience(website, WebsiteVisibility.PROTECTED, review.title(), review.description());
        website.setVisibility(WebsiteVisibility.PROTECTED);
        website.setVersion(1);
        policy.requireWebsitePublication(website);
        Post p = Post.builder().id(4L).website(website).version(0).slug("article").title("Synthetic article").content("Reviewed body").build();
        policy.requirePostPublication(p);
        website.setVersion(2);
        policy.requireCode(website, now, new CreateAccessCodeRequest(now.plusSeconds(3600), 1));
        byte[] returned = policy.limiterSecret();
        returned[0] = 0;
        assertThat(policy.limiterSecret()[0]).isEqualTo((byte) 1);
        assertThat(policy.localScope(review.slug())).isEqualTo(review);
    }

    @Test
    void publicForeignAndUnreviewedRevisionsAreClosed() {
        assertThatThrownBy(() -> policy.requireAudience(website, WebsiteVisibility.PUBLIC, review.title(), review.description())).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> policy.requireAudience(website, WebsiteVisibility.PROTECTED, "Unreviewed", review.description())).isInstanceOf(WebsiteException.class);
        website.setVersion(1);
        assertThatThrownBy(() -> policy.requireAudience(website, WebsiteVisibility.PROTECTED, review.title(), review.description())).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> policy.localScope("foreign")).isInstanceOf(RuntimeException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3601, 604800})
    void expiredOrOverlongCodeCannotBeIssued(int seconds) {
        website.setVisibility(WebsiteVisibility.PROTECTED);
        website.setVersion(2);
        assertThatThrownBy(() -> policy.requireCode(website, now, new CreateAccessCodeRequest(now.plusSeconds(seconds), 1))).isInstanceOf(WebsiteException.class);
    }

    @Test
    void missingExpiryMultipleUsesAndOldCodesAreDenied() {
        website.setVisibility(WebsiteVisibility.PROTECTED);
        website.setVersion(2);
        assertThatThrownBy(() -> policy.requireCode(website, now, new CreateAccessCodeRequest(null, 1))).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> policy.requireCode(website, now, new CreateAccessCodeRequest(now.plusSeconds(60), 2))).isInstanceOf(WebsiteException.class);
        AccessCode code = AccessCode.builder().issuedAt(now.minusSeconds(1)).validUntil(now.plusSeconds(10)).maxUses(1).build();
        assertThatThrownBy(() -> policy.requireExchange(website, code)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void deadlineRollbackRuntimeFailureAndCloseNeverFallback() {
        when(clock.now()).thenReturn(now.minusSeconds(1));
        assertThatThrownBy(policy::requireApproved).isInstanceOf(WebsiteException.class);
        when(clock.now()).thenReturn(now.plusSeconds(604800));
        assertThatThrownBy(policy::requireApproved).isInstanceOf(WebsiteException.class);
        when(clock.now()).thenReturn(now);
        doThrow(WebsiteException.unavailable()).when(runtime).requireValid();
        assertThatThrownBy(policy::requireApproved).isInstanceOf(WebsiteException.class);
        policy.close();
        assertThatThrownBy(policy::limiterSecret).isInstanceOf(WebsiteException.class);
    }

    @Test
    void invalidKeyAndExtendedRunFailConstruction() {
        assertThatThrownBy(() -> new LocalProtectedSharingPolicy(runtime, clock, now, now.plusSeconds(604801), review,
                new byte[32], new byte[48], new byte[48])).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> new LocalProtectedSharingPolicy(runtime, clock, now, now.plusSeconds(100), review,
                new byte[31], new byte[48], new byte[48])).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> new LocalProtectedSharingPolicy(runtime, clock, now, now.plusSeconds(100), review,
                new byte[32], new byte[32], new byte[48])).isInstanceOf(WebsiteException.class);
    }

    @Test
    void grantFromWiderPolicyCannotSneakIntoLocalReads() {
        assertThat(policy.acceptsLocalGrant(new LocalGrantReview(now, now.plusSeconds(3600), 1, now, now.plusSeconds(900)))).isTrue();
        assertThat(policy.acceptsLocalGrant(new LocalGrantReview(now, now.plusSeconds(3601), 1, now, now.plusSeconds(900)))).isFalse();
        assertThat(policy.acceptsLocalGrant(new LocalGrantReview(now, now.plusSeconds(60), 2, now, now.plusSeconds(60)))).isFalse();
        assertThat(policy.acceptsLocalGrant(new LocalGrantReview(now, now.plusSeconds(3600), 1, now, now.plusSeconds(901)))).isFalse();
    }
}
