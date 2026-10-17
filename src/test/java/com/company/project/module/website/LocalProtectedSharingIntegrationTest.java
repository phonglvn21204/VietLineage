package com.company.project.module.website;

import com.company.project.module.website.dto.request.CreateAccessCodeRequest;
import com.company.project.module.website.entity.AccessCode;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.model.LocalGrantReview;
import com.company.project.module.website.model.LocalSharingScope;
import com.company.project.module.website.support.LocalProtectedSharingPolicy;
import com.company.project.module.website.support.LocalSharingRuntime;
import com.company.project.module.website.repository.PostRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.security.SecureRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

class LocalProtectedSharingIntegrationTest extends WebsiteSharingFixture {
    @Autowired protected PostRepository postRepository;
    protected LocalProtectedSharingPolicy local;
    protected LocalSharingScope review;
    protected JsonNode published;
    protected JsonNode first;
    protected JsonNode second;

    protected LocalSharingRuntime runtime() {
        // H2 verifies policy/SQL behavior only; native subclass attests its actual HTTP runtime.
        return mock(LocalSharingRuntime.class);
    }

    @BeforeEach
    void localFixture() throws Exception {
        slug = "synthetic-local-" + UUID.randomUUID();
        JsonNode w = send(owner, "POST", web(), Map.of("slug", slug, "title", "Synthetic local", "description", "Reviewed local text"), 201).path("data");
        first = send(owner, "POST", web() + "/posts", Map.of("slug", "approved-a", "title", "Approved A", "content", "Synthetic reviewed A"), 201).path("data");
        second = send(owner, "POST", web() + "/posts", Map.of("slug", "approved-b", "title", "Approved B", "content", "Synthetic reviewed B"), 201).path("data");
        review = new LocalSharingScope(clan.getId(), w.path("id").asLong(), owner.getId(), w.path("version").asLong(),
                WebsiteVisibility.PRIVATE, slug, "Synthetic local", "Reviewed local text", List.of(
                new LocalSharingScope.PostReview(first.path("id").asLong(), 0, "approved-a", "Approved A", "Synthetic reviewed A", null),
                new LocalSharingScope.PostReview(second.path("id").asLong(), 0, "approved-b", "Approved B", "Synthetic reviewed B", null)));
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        local = new LocalProtectedSharingPolicy(runtime(), clock, now.minusSeconds(1), now.plusSeconds(604799), review,
                key, new byte[48], new byte[48]);
        delegate(local);
        w = send(owner, "PATCH", web(), Map.of("version", w.path("version").asLong(), "visibility", "PROTECTED"), 200).path("data");
        for (JsonNode p : List.of(first, second)) {
            send(owner, "POST", web() + "/posts/" + p.path("id").asLong() + "/publish",
                    Map.of("version", 0, "acknowledgeAudienceDisclosure", true), 200);
        }
        published = publish(w);
    }

    protected void delegate(LocalProtectedSharingPolicy policy) {
        doAnswer(c -> { policy.requireApproved(); return null; }).when(sharingPolicy).requireApproved();
        doAnswer(c -> policy.limiterSecret()).when(sharingPolicy).limiterSecret();
        doAnswer(c -> policy.localScope(c.getArgument(0))).when(sharingPolicy).localScope(anyString());
        doAnswer(c -> { policy.requireAudience(c.getArgument(0), c.getArgument(1), c.getArgument(2), c.getArgument(3)); return null; })
                .when(sharingPolicy).requireAudience(any(ClanWebsite.class), any(WebsiteVisibility.class), anyString(), anyString());
        doAnswer(c -> { policy.requireWebsitePublication(c.getArgument(0)); return null; }).when(sharingPolicy).requireWebsitePublication(any(ClanWebsite.class));
        doAnswer(c -> { policy.requirePostPublication(c.getArgument(0)); return null; }).when(sharingPolicy).requirePostPublication(any(Post.class));
        doAnswer(c -> { policy.requireCode(c.getArgument(0), c.getArgument(1), c.getArgument(2)); return null; })
                .when(sharingPolicy).requireCode(any(ClanWebsite.class), any(), any(CreateAccessCodeRequest.class));
        doAnswer(c -> { policy.requireExchange(c.getArgument(0), c.getArgument(1)); return null; })
                .when(sharingPolicy).requireExchange(any(ClanWebsite.class), any(AccessCode.class));
        doAnswer(c -> policy.acceptsLocalGrant(c.getArgument(0))).when(sharingPolicy).acceptsLocalGrant(any(LocalGrantReview.class));
    }

    protected JsonNode localCode() throws Exception {
        return send(owner, "POST", web() + "/access-codes", Map.of("maxUses", 1, "expiresAt", now.plusSeconds(3600).toString()), 201).path("data");
    }

    protected String token() throws Exception {
        return exchange(localCode()).path("accessToken").asText();
    }

    @Test
    void codeCapsAndSingleUsePreserveCurrentDto() throws Exception {
        send(owner, "POST", web() + "/access-codes", Map.of("maxUses", 1), 400);
        send(owner, "POST", web() + "/access-codes", Map.of("maxUses", 2, "expiresAt", now.plusSeconds(60).toString()), 400);
        send(owner, "POST", web() + "/access-codes", Map.of("maxUses", 1, "expiresAt", now.plusSeconds(3601).toString()), 400);
        JsonNode c = localCode();
        exchange(c);
        guestCall("POST", "/access", null, Map.of("code", c.path("code").asText()), 404);
        assertThat(codes.findById(c.at("/metadata/id").asLong()).orElseThrow().getUsedCount()).isEqualTo(1);
    }

    @Test
    void grantReadProjectionAndCountAreScopedBeforePaging() throws Exception {
        String token = token();
        guestCall("GET", "", token, null, 200);
        JsonNode page = guestCall("GET", "/posts?size=1", token, null, 200).path("data");
        assertThat(page.path("totalElements").asLong()).isEqualTo(2);
        assertThat(page.path("content").size()).isEqualTo(1);
        String a = page.path("content").get(0).path("slug").asText();
        String b = guestCall("GET", "/posts?page=1&size=1", token, null, 200).at("/data/content/0/slug").asText();
        assertThat(a).isNotEqualTo(b);
        guestCall("GET", "/posts/approved-a", token, null, 200);
        guestCall("GET", "/posts/foreign", token, null, 404);
        guestCall("GET", "", null, null, 404);
    }

    @Test
    void unreviewedRowsAndEditedRevisionsNeverAffectGuestCount() throws Exception {
        JsonNode p = send(owner, "POST", web() + "/posts", Map.of("slug", "unreviewed", "title", PRIVATE_MARKER, "content", PRIVATE_MARKER), 201).path("data");
        send(owner, "POST", web() + "/posts/" + p.path("id").asLong() + "/publish", Map.of("version", 0, "acknowledgeAudienceDisclosure", true), 503);
        String token = token();
        tx(() -> {
            Post row = postRepository.findById(first.path("id").asLong()).orElseThrow();
            row.setContent("Changed after review");
            postRepository.flush();
        });
        assertThat(guestCall("GET", "/posts", token, null, 200).at("/data/totalElements").asLong()).isEqualTo(1);
        guestCall("GET", "/posts/approved-a", token, null, 404);
        guestCall("GET", "/posts/unreviewed", token, null, 404);
    }

    @Test
    void publicAndForeignWebsiteReadsAreDeniedEvenWithLocalGrant() throws Exception {
        String token = token();
        tx(() -> {
            ClanWebsite row = websites.findById(review.websiteId()).orElseThrow();
            row.setVisibility(WebsiteVisibility.PUBLIC);
            websites.flush();
        });
        guestCall("GET", "", token, null, 404);
        guestCall("GET", "/posts", token, null, 404);
        guestCall("GET", "/posts/approved-a", token, null, 404);
    }

    @Test
    void stopDoesNotNeedPolicyAndCannotRestoreOldReview() throws Exception {
        String token = token();
        send(owner, "POST", web() + "/unpublish", Map.of("version", published.path("version").asLong()), 200);
        guestCall("GET", "", token, null, 404);
        JsonNode current = send(owner, "GET", web(), null, 200).path("data");
        send(owner, "PATCH", web(), Map.of("version", current.path("version").asLong(), "visibility", "PUBLIC"), 503);
        local.close();
        send(owner, "PATCH", web(), Map.of("version", current.path("version").asLong(), "visibility", "PRIVATE"), 200);
    }

    @Test
    void expiryAndRunDeadlineCloseWithoutUsageReset() throws Exception {
        JsonNode c = localCode();
        String token = exchange(c).path("accessToken").asText();
        guestCall("POST", "/access", null, Map.of("code", c.path("code").asText()), 404);
        doReturn(now.plusSeconds(900)).when(clock).now();
        guestCall("GET", "", token, null, 404);
        doReturn(now.plusSeconds(604799)).when(clock).now();
        guestCall("GET", "", token, null, 503);
        assertThat(codes.findById(c.at("/metadata/id").asLong()).orElseThrow().getUsedCount()).isEqualTo(1);
    }
}
