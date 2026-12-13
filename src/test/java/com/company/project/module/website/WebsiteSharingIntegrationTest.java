package com.company.project.module.website;

import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.entity.User;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.entity.MediaAsset;
import static com.company.project.module.media.enums.MediaType.IMAGE;
import com.company.project.module.media.repository.MediaAssetRepository;
import org.springframework.beans.factory.annotation.Autowired;
import com.company.project.module.media.repository.MediaAlbumRepository;
import org.springframework.data.domain.PageRequest;
import com.company.project.module.website.entity.AccessCode;
import com.company.project.module.website.support.WebsiteSecrets;
import com.company.project.module.website.exception.WebsiteException;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.mock.mockito.SpyBean;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.clearInvocations;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

class WebsiteSharingIntegrationTest extends WebsiteSharingFixture {
    @Autowired private MediaAssetRepository assets;
    @SpyBean private AuditLogRepository audit;
    @org.springframework.beans.factory.annotation.Autowired private MediaAlbumRepository albums;
    @Autowired private FamilyBranchRepository branches;

    @Test
    void sharedAlbumRechecksProfilePrivacyBeforePaging() throws Exception {
        JsonNode website = site("PUBLIC");
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Shared fixture").build());
        MediaAsset hidden = assets.saveAndFlush(MediaAsset.builder().album(album).uploader(owner)
                .mediaType(IMAGE).caption("Private caption").fileUrl("https://example.test/hidden.jpg").build());
        tx(() -> {
            var profile = members.findById(member.getId()).orElseThrow();
            profile.getMediaAssets().add(hidden);
            profile.setVisibility(GenealogyVisibility.RESTRICTED);
        });
        send(owner, "PUT", web() + "/selection", Map.of("version", website.path("version").asLong(),
                "treeIds", List.of(), "eventIds", List.of(), "albumIds", List.of(album.getId()),
                "guestAlbumIds", List.of(album.getId())), 200);
        JsonNode result = guestCall("GET", "/albums/" + album.getId(), null, null, 200);
        assertThat(result.at("/data/images/totalElements").asLong()).isZero();
        assertThat(result.toString()).doesNotContain("Private caption", "hidden.jpg");
        tx(() -> members.findById(member.getId()).orElseThrow().setVisibility(GenealogyVisibility.MEMBERS_ONLY));
        assertThat(guestCall("GET", "/albums/" + album.getId(), null, null, 200)
                .at("/data/images/totalElements").asLong()).isEqualTo(1);
        tx(() -> members.findById(member.getId()).orElseThrow().setArchived(true));
        assertThat(guestCall("GET", "/albums/" + album.getId(), null, null, 200)
                .at("/data/images/totalElements").asLong()).isZero();
        verify(storage).mediaAssetDownload(hidden.getFileUrl(), owner.getId());
        clearInvocations(storage);
    }

    @Test
    void guestTreeRequiresExplicitSelectionAndFiltersRestrictedProfiles() throws Exception {
        JsonNode website = site("PUBLIC");
        var restricted = newMember(tree, "Restricted person");
        tx(() -> {
            member.setBiography("Shared family history");
            members.saveAndFlush(member);
            restricted.setVisibility(GenealogyVisibility.RESTRICTED);
            members.saveAndFlush(restricted);
        });
        guestCall("GET", "/trees", null, null, 200);
        guestCall("GET", "/trees/" + tree.getId() + "/graph", null, null, 404);
        send(owner, "PUT", web() + "/selection", Map.of("version", website.path("version").asLong(),
                "treeIds", List.of(), "eventIds", List.of(), "albumIds", List.of(),
                "guestTreeIds", List.of(tree.getId())), 400);
        JsonNode selected = send(owner, "PUT", web() + "/selection", Map.of("version", website.path("version").asLong(),
                "treeIds", List.of(tree.getId()), "eventIds", List.of(), "albumIds", List.of(),
                "guestTreeIds", List.of(tree.getId())), 200).path("data");
        assertThat(selected.path("guestTreeIds").get(0).asLong()).isEqualTo(tree.getId());
        assertThat(guestCall("GET", "/trees", null, null, 200).at("/data/0/name").asText()).isEqualTo(tree.getName());
        JsonNode graph = guestCall("GET", "/trees/" + tree.getId() + "/graph", null, null, 200).path("data");
        assertThat(graph.path("nodes").size()).isEqualTo(1);
        assertThat(graph.at("/nodes/0/fullName").asText()).isEqualTo(member.getFullName());
        assertThat(graph.toString()).doesNotContain("Restricted person");
        JsonNode detail = guestCall("GET", "/trees/" + tree.getId() + "/members/" + member.getId(), null, null, 200)
                .path("data");
        assertThat(detail.path("fullName").asText()).isEqualTo(member.getFullName());
        assertThat(detail.path("biography").asText()).isEqualTo("Shared family history");
        assertThat(detail.has("userId")).isFalse();
        guestCall("GET", "/trees/" + tree.getId() + "/members/" + restricted.getId(), null, null, 404);
        guestCall("GET", "/trees/999999/graph", null, null, 404);
        send(owner, "PUT", web() + "/selection", Map.of("version", selected.path("version").asLong(),
                "treeIds", List.of(tree.getId()), "eventIds", List.of(), "albumIds", List.of(),
                "guestTreeIds", List.of()), 200);
        guestCall("GET", "/trees/" + tree.getId() + "/graph", null, null, 404);
    }

    @Test
    void guestsReadOnlyExplicitlySharedEventsAndAlbums() throws Exception {
        JsonNode website = site("PUBLIC");
        Event event = event(EventStatus.PUBLISHED);
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Public family photos").build());
        guestCall("GET", "/events", null, null, 200);
        assertThat(guestCall("GET", "/albums", null, null, 200).at("/data/0").isMissingNode()).isTrue();
        send(owner, "PUT", web() + "/selection", Map.of("version", website.path("version").asLong(),
                "treeIds", List.of(), "eventIds", List.of(event.getId()), "albumIds", List.of(album.getId()),
                "guestEventIds", List.of(event.getId()), "guestAlbumIds", List.of(album.getId())), 200);
        assertThat(guestCall("GET", "/events", null, null, 200).at("/data/0/name").asText()).isEqualTo(event.getName());
        assertThat(guestCall("GET", "/albums", null, null, 200).at("/data/0/name").asText()).isEqualTo(album.getName());
        guestCall("GET", "/albums/999999", null, null, 404);
        assertThat(guestCall("GET", "/albums/" + album.getId(), null, null, 200).at("/data/images/content").isArray()).isTrue();
        tx(() -> events.findById(event.getId()).orElseThrow().setStatus(EventStatus.CANCELLED));
        assertThat(guestCall("GET", "/events", null, null, 200).at("/data/0").isMissingNode()).isTrue();
    }

    @Test
    void guestEventReadHidesBranchEventsEvenIfAnOldSelectionContainsTheirIds() throws Exception {
        site("PUBLIC");
        FamilyBranch branch = new FamilyBranch();
        branch.setTree(tree);
        branch.setRootMember(member);
        branch.setName("Private branch");
        branch = branches.saveAndFlush(branch);
        Event branchEvent = events.saveAndFlush(Event.builder().clan(clan).branch(branch).organizer(owner)
                .financePlanRequired(false).name("Branch-only gathering").type(EventType.OTHER)
                .status(EventStatus.PUBLISHED).startTime(START).build());
        tx(() -> websites.findBySlug(slug).orElseThrow()
                .setSelectionJson("{\"guestEventIds\":[" + branchEvent.getId() + "]}"));

        JsonNode result = guestCall("GET", "/events", null, null, 200);
        assertThat(result.at("/data/0").isMissingNode()).isTrue();
        assertThat(result.toString()).doesNotContain("Branch-only gathering");
    }

    @Test
    void protectedGrantIsOpaqueScopeBoundAndCodeUseIsIssuanceOnly() throws Exception {
        site("PROTECTED");
        JsonNode c = code(1);
        JsonNode g = exchange(c);
        String token = g.path("accessToken").asText();
        assertThat(token).hasSize(43);
        AccessCode row = codes.findById(c.at("/metadata/id").asLong()).orElseThrow();
        assertThat(row.getCode()).isNull();
        assertThat(row.getExpiresAt()).isNull();
        assertThat(row.getCodeDigest()).isEqualTo(WebsiteSecrets.digest(c.path("code").asText()));
        assertThat(row.getUsedCount()).isEqualTo(1);
        assertThat(grants.findAll().stream().filter(x -> x.getWebsiteId().equals(row.getWebsite().getId())).toList()).hasSize(1)
                .allSatisfy(x -> assertThat(x.getTokenDigest()).isEqualTo(WebsiteSecrets.digest(token)));
        guestCall("GET", "", token, null, 200);
        guestCall("GET", "/events", token, null, 200);
        guestCall("GET", "/albums", token, null, 200);
        guestCall("GET", "/events", null, null, 404);
        guestCall("GET", "/albums", null, null, 404);
        guestCall("GET", "", token, null, 200);
        guestCall("GET", "", null, null, 404);
        guestCall("GET", "", WebsiteSecrets.generate(), null, 404);
        guestCall("POST", "/access", null, Map.of("code", c.path("code").asText()), 404);
        assertThat(codes.findById(row.getId()).orElseThrow().getUsedCount()).isEqualTo(1);
        String previous = slug;
        slug = "missing-synthetic";
        guestCall("GET", "", token, null, 404);
        slug = previous;
        JsonNode metadata = send(owner, "GET", web() + "/access-codes", null, 200).path("data");
        assertThat(metadata.toString()).doesNotContain(c.path("code").asText(), token, "codeDigest", "tokenDigest", "note", "accessLogs");
    }

    @Test
    void publicReadsOnlyCurrentPublishedScalarContentWithMatchingCount() throws Exception {
        site("PUBLIC");
        post("article-a");
        post("article-b");
        send(owner, "POST", web() + "/posts", Map.of("slug", "draft-only", "title", "Private draft", "content", PRIVATE_MARKER), 201);
        JsonNode site = guestCall("GET", "", null, null, 200).path("data");
        List<String> fields = new ArrayList<>();
        site.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder("slug", "title", "description", "theme", "themeConfiguration");
        JsonNode a = guestCall("GET", "/posts?size=1", null, null, 200).path("data");
        JsonNode b = guestCall("GET", "/posts?size=1&page=1", null, null, 200).path("data");
        assertThat(a.path("totalElements").asInt()).isEqualTo(2);
        assertThat(a.at("/content/0/slug")).isNotEqualTo(b.at("/content/0/slug"));
        JsonNode detail = guestCall("GET", "/posts/article-a", null, null, 200);
        assertThat(detail.toString()).doesNotContain("author", "owner", "coverImage", "property", "email", "phone");
        guestCall("GET", "/posts/draft-only", null, null, 404);
        send(reader, "GET", web() + "/content", null, 200);
        send(reader, "GET", web() + "/content/posts", null, 200);
    }

    @Test
    void codeRevocationAndUnpublishInvalidateExistingGrantsWithoutDeletingHistory() throws Exception {
        JsonNode w = site("PROTECTED");
        JsonNode c = code(2);
        String token = exchange(c).path("accessToken").asText();
        long id = c.at("/metadata/id").asLong();
        send(owner, "POST", web() + "/access-codes/" + id + "/revoke", Map.of("version", 0), 409);
        send(owner, "POST", web() + "/access-codes/" + id + "/revoke", Map.of("version", 1), 200);
        guestCall("GET", "", token, null, 404);
        guestCall("POST", "/access", null, Map.of("code", c.path("code").asText()), 404);
        JsonNode c2 = code(2);
        String t2 = exchange(c2).path("accessToken").asText();
        JsonNode hidden = send(owner, "POST", web() + "/unpublish", Map.of("version", w.path("version").asLong()), 200).path("data");
        guestCall("GET", "", t2, null, 404);
        publish(hidden);
        guestCall("GET", "", t2, null, 404);
        guestCall("POST", "/access", null, Map.of("code", c2.path("code").asText()), 404);
        assertThat(codes.existsById(id)).isTrue();
    }

    @Test
    void visibilityChangeHidesVersionBumpsPostsAndNeverInheritsApproval() throws Exception {
        JsonNode w = site("PRIVATE");
        JsonNode p = post("reviewed-private");
        JsonNode hidden = send(owner, "POST", web() + "/unpublish", Map.of("version", w.path("version").asLong()), 200).path("data");
        JsonNode changed = send(owner, "PATCH", web(), Map.of("version", hidden.path("version").asLong(), "visibility", "PUBLIC"), 200).path("data");
        JsonNode managed = send(owner, "GET", web() + "/posts/" + p.path("id").asLong(), null, 200).path("data");
        assertThat(managed.path("status").asText()).isEqualTo("HIDDEN");
        assertThat(managed.path("version").asLong()).isEqualTo(p.path("version").asLong() + 1);
        publish(changed);
        guestCall("GET", "/posts/reviewed-private", null, null, 404);
        assertThat(guestCall("GET", "/posts", null, null, 200).at("/data/totalElements").asInt()).isZero();
        send(owner, "PATCH", web() + "/posts/" + p.path("id").asLong(), Map.of("version", p.path("version").asLong(), "title", "Stale"), 409);
    }

    @Test
    void expiryIsExclusiveInstantAndGrantNeverExceedsCodeExpiry() throws Exception {
        site("PROTECTED");
        JsonNode c = send(owner, "POST", web() + "/access-codes", Map.of("maxUses", 3, "expiresAt", now.plusSeconds(60).toString()), 201).path("data");
        JsonNode g = exchange(c);
        assertThat(Instant.parse(g.path("expiresAt").asText())).isEqualTo(now.plusSeconds(60));
        doReturn(now.plusSeconds(60)).when(clock).now();
        guestCall("GET", "", g.path("accessToken").asText(), null, 404);
        guestCall("POST", "/access", null, Map.of("code", c.path("code").asText()), 404);
    }

    @Test
    void quotaCommitsBeforeFailedLookupAndIsBoundedIgnoringForwardedHeaders() throws Exception {
        slug = "missing-synthetic";
        for (int i = 0; i < 30; i++) {
            guestCall("GET", "", null, null, 404);
        }
        var result = mvc.perform(get(guest()).header("X-Forwarded-For", "203.0.113.19")).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(429);
        assertThat(budgets.findById(0).orElseThrow().getAttempts()).isEqualTo(30);
        assertThat(budgets.count()).isEqualTo(129);
        doReturn(now.plusSeconds(60)).when(clock).now();
        guestCall("GET", "", null, null, 404);
        assertThat(budgets.findById(0).orElseThrow().getAttempts()).isEqualTo(1);
    }

    @Test
    void missingLimiterStateFailsClosedBeforeAnyWebsiteLookup() throws Exception {
        slug = "missing-synthetic";
        budgets.deleteById(0);
        guestCall("GET", "", null, null, 503);
    }

    @Test
    void invalidSuppliedJwtCannotFallBackToAnonymousOnPublicRoutes() throws Exception {
        site("PUBLIC");
        var result = mvc.perform(get(guest()).header("Authorization", "Bearer invalid-synthetic")).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(401);
        assertThat(json.readTree(result.getResponse().getContentAsString()).has("data")).isFalse();
        assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(budgets.findById(0).orElseThrow().getAttempts()).isZero();
        send(reader, "GET", guest(), null, 200);
        var duplicate = mvc.perform(get(guest()).header("Authorization", bearer(reader), "Bearer invalid")).andReturn();
        assertThat(duplicate.getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void changedOrInactiveOwnerHidesSitePostsGrantsAndExchange() throws Exception {
        site("PROTECTED");
        JsonNode c = code(3);
        String token = exchange(c).path("accessToken").asText();
        post("article-a");
        tx(() -> em.find(User.class, owner.getId()).setStatus(UserStatus.INACTIVE));
        guestCall("GET", "", token, null, 404);
        guestCall("GET", "/posts", token, null, 404);
        guestCall("GET", "/posts/article-a", token, null, 404);
        guestCall("POST", "/access", null, Map.of("code", c.path("code").asText()), 404);
    }

    @Test
    void auditFailureRollsBackCodeCounterGrantAndVisibilityChanges() throws Exception {
        JsonNode w = site("PROTECTED");
        JsonNode c = code(1);
        long before = grants.count();
        doThrow(new IllegalStateException("Synthetic audit failure")).when(audit).saveAndFlush(any());
        guestCall("POST", "/access", null, Map.of("code", c.path("code").asText()), 500);
        assertThat(codes.findById(c.at("/metadata/id").asLong()).orElseThrow().getUsedCount()).isZero();
        assertThat(grants.count()).isEqualTo(before);
        assertThat(budgets.findById(0).orElseThrow().getAttempts()).isEqualTo(1);
        send(owner, "POST", web() + "/unpublish", Map.of("version", w.path("version").asLong()), 500);
        assertThat(websites.findByClanId(clan.getId()).orElseThrow().getIsPublished()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUBLIC", "PRIVATE"})
    void nonProtectedSitesCannotIssueOrExchangeCodes(String visibility) throws Exception {
        site(visibility);
        send(owner, "POST", web() + "/access-codes", Map.of("maxUses", 1), 404);
        guestCall("POST", "/access", null, Map.of("code", WebsiteSecrets.generate()), 404);
    }

    @Test
    void ownerOnlyMetadataAndWrongCodeScopeNeverLeakLegacySecrets() throws Exception {
        site("PROTECTED");
        JsonNode c = code(1);
        send(reader, "GET", web() + "/access-codes", null, 403);
        send(reader, "POST", web() + "/access-codes", Map.of("maxUses", 1), 403);
        send(owner, "POST", web() + "/access-codes/999999999/revoke", Map.of("version", 0), 404);
        tx(() -> codes.saveAndFlush(AccessCode.builder().website(websites.findByClanId(clan.getId()).orElseThrow())
                .code("synthetic-legacy-plaintext").isActive(true).build()));
        JsonNode list = send(owner, "GET", web() + "/access-codes", null, 200);
        assertThat(list.toString()).doesNotContain("synthetic-legacy-plaintext", c.path("code").asText());
        assertThat(list.at("/data/content/0/isActive").asBoolean()).isFalse();
    }

    @Test
    void globalQuotaAndMissingSecretAreIndependentFailClosedGates() throws Exception {
        slug = "missing-synthetic";
        tx(() -> {
            var global = budgets.findById(0).orElseThrow();
            global.setWindowStart(now);
            global.setAttempts(500);
        });
        guestCall("GET", "", null, null, 429);
        assertThat(budgets.findById(0).orElseThrow().getAttempts()).isEqualTo(500);
        when(sharingPolicy.limiterSecret()).thenReturn(null);
        guestCall("GET", "", null, null, 503);
    }

    @Test
    void normalGrantExpiresAtFifteenMinutesEvenWhenCodeRemainsValid() throws Exception {
        site("PROTECTED");
        JsonNode c = code(3);
        JsonNode g = exchange(c);
        assertThat(Instant.parse(g.path("expiresAt").asText())).isEqualTo(now.plusSeconds(900));
        doReturn(now.plusSeconds(899)).when(clock).now();
        guestCall("GET", "", g.path("accessToken").asText(), null, 200);
        doReturn(now.plusSeconds(900)).when(clock).now();
        guestCall("GET", "", g.path("accessToken").asText(), null, 404);
        guestCall("POST", "/access", null, Map.of("code", c.path("code").asText()), 200);
    }

    @Test
    void auditFailureDuringVisibilityChangeRollsBackHiddenPostsAndEpochs() throws Exception {
        JsonNode w = site("PRIVATE");
        JsonNode p = post("retained-review");
        JsonNode hidden = send(owner, "POST", web() + "/unpublish", Map.of("version", w.path("version").asLong()), 200).path("data");
        doThrow(new IllegalStateException("Synthetic audit failure")).when(audit).saveAndFlush(any());
        send(owner, "PATCH", web(), Map.of("version", hidden.path("version").asLong(), "visibility", "PUBLIC"), 500);
        var row = websites.findByClanId(clan.getId()).orElseThrow();
        assertThat(row.getAudienceEpoch()).isZero();
        assertThat(row.getAccessEpoch()).isEqualTo(1);
        assertThat(row.getVersion()).isEqualTo(hidden.path("version").asLong());
        reset(audit);
        JsonNode current = send(owner, "GET", web() + "/posts/" + p.path("id").asLong(), null, 200).path("data");
        assertThat(current.path("status").asText()).isEqualTo("PUBLISHED");
        assertThat(current.path("version").asLong()).isEqualTo(p.path("version").asLong());
    }

    @Test
    void ownerTransferBlocksPreviousCodesAndReviewDoesNotRestoreThem() throws Exception {
        JsonNode w = site("PROTECTED");
        JsonNode c = code(3);
        String token = exchange(c).path("accessToken").asText();
        User replacement = newUser();
        tx(() -> em.find(Clan.class, clan.getId()).setOwner(replacement));
        guestCall("GET", "", token, null, 404);
        guestCall("POST", "/access", null, Map.of("code", c.path("code").asText()), 404);
        JsonNode hidden = send(replacement, "POST", web() + "/unpublish", Map.of("version", w.path("version").asLong()), 200).path("data");
        send(replacement, "POST", web() + "/publish", Map.of("version", hidden.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200);
        guestCall("GET", "", token, null, 404);
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 2592001})
    void expiryMustBeFutureAndAtMostThirtyDays(long seconds) throws Exception {
        site("PROTECTED");
        send(owner, "POST", web() + "/access-codes", Map.of("maxUses", 1, "expiresAt", now.plusSeconds(seconds).toString()), 400);
        assertThat(codes.findByWebsiteIdOrderByIdDesc(websites.findByClanId(clan.getId()).orElseThrow().getId(),
                PageRequest.of(0, 10))).isEmpty();
    }

    @Test
    void querySecretsDuplicateHeadersAndWrongScopeNeverGrantAccess() throws Exception {
        site("PROTECTED");
        JsonNode c = code(3);
        String token = exchange(c).path("accessToken").asText();
        guestCall("GET", "?accessToken=synthetic-secret", null, null, 400);
        guestCall("GET", "/posts?page=0&page=1", token, null, 400);
        var duplicate = mvc.perform(get(guest()).header("X-Website-Access-Token", token, token)).andReturn();
        assertThat(duplicate.getResponse().getStatus()).isEqualTo(400);
        String previous = slug;
        var otherClan = newClan(owner);
        JsonNode other = send(owner, "POST", "/api/v1/clans/" + otherClan.getId() + "/website",
                Map.of("slug", "other-synthetic", "title", "Synthetic", "description", "Synthetic"), 201).path("data");
        send(owner, "PATCH", "/api/v1/clans/" + otherClan.getId() + "/website", Map.of("version", 0, "visibility", "PROTECTED"), 200);
        send(owner, "POST", "/api/v1/clans/" + otherClan.getId() + "/website/publish", Map.of("version", 1, "acknowledgeAudienceDisclosure", true), 200);
        slug = other.path("slug").asText();
        guestCall("GET", "", token, null, 404);
        guestCall("POST", "/access", null, Map.of("code", c.path("code").asText()), 404);
        slug = previous;
    }

    @Test
    void protectedPostsRequireCurrentGrantForDetailPageAndCount() throws Exception {
        site("PROTECTED");
        JsonNode c = code(2);
        String token = exchange(c).path("accessToken").asText();
        post("protected-article");
        guestCall("GET", "/posts", null, null, 404);
        guestCall("GET", "/posts/protected-article", null, null, 404);
        assertThat(guestCall("GET", "/posts", token, null, 200).at("/data/totalElements").asInt()).isEqualTo(1);
        guestCall("GET", "/posts/protected-article", token, null, 200);
        send(owner, "POST", web() + "/access-codes/" + c.at("/metadata/id").asLong() + "/revoke", Map.of("version", 1), 200);
        guestCall("GET", "/posts", token, null, 404);
        guestCall("GET", "/posts/protected-article", token, null, 404);
    }

    @Test
    void withdrawingPolicyStillAllowsRevokeUnpublishAndReturnToPrivate() throws Exception {
        JsonNode w = site("PROTECTED");
        JsonNode c = code(2);
        doThrow(WebsiteException.unavailable()).when(sharingPolicy).requireApproved();
        send(owner, "POST", web() + "/access-codes/" + c.at("/metadata/id").asLong() + "/revoke", Map.of("version", 0), 200);
        JsonNode hidden = send(owner, "POST", web() + "/unpublish", Map.of("version", w.path("version").asLong()), 200).path("data");
        JsonNode changed = send(owner, "PATCH", web(), Map.of("version", hidden.path("version").asLong(), "visibility", "PRIVATE"), 200).path("data");
        publish(changed);
        guestCall("GET", "", null, null, 503);
    }

    @Test
    void secretWhitespaceAndClientChosenMetadataAreNotNormalizedOrAccepted() throws Exception {
        site("PROTECTED");
        JsonNode c = code(2);
        guestCall("POST", "/access", null, Map.of("code", " " + c.path("code").asText()), 400);
        guestCall("POST", "/access?code=synthetic", null, Map.of("code", c.path("code").asText()), 400);
        guestCall("POST", "/access", null, Map.of("code", c.path("code").asText(), "clanId", clan.getId()), 400);
        assertThat(codes.findById(c.at("/metadata/id").asLong()).orElseThrow().getUsedCount()).isZero();
        assertThat(budgets.findById(0).orElseThrow().getAttempts()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET:", "GET:/posts", "GET:/posts/article-a", "POST:/access"})
    void allGuestPatternsRejectSuppliedInvalidAuthenticationBeforePolicyOrLookup(String route) throws Exception {
        slug = "missing-synthetic";
        String[] parts = route.split(":", -1);
        var req = request(HttpMethod.valueOf(parts[0]), guest() + parts[1]).header("Authorization", "Bearer invalid-synthetic");
        if ("POST".equals(parts[0])) {
            req.contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"invalid\"}");
        }
        var response = mvc.perform(req).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(json.readTree(response.getContentAsString()).has("data")).isFalse();
        assertThat(budgets.findById(0).orElseThrow().getAttempts()).isZero();
    }
}
