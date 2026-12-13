package com.company.project.module.website;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAlbumRepository;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.website.repository.WebsitePostAssetRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Committed HTTP/H2 behavior with deterministic repository fault injection; no live object storage. */
class WebsitePostMediaDecisionIntegrationTest extends WebsiteSharingFixture {
    @Autowired private MediaAlbumRepository albums;
    @SpyBean private MediaAssetRepository assets;
    @Autowired private WebsitePostAssetRepository postAssets;
    @Autowired private JdbcTemplate jdbc;
    private long websiteId;

    @AfterEach
    void verifiedStorageCallsStayLocalToThisTest() {
        clearInvocations(storage);
    }

    @Test
    void guestAttachmentMembershipIsSpecificToTheRequestedPostEvenWithinOneAlbum() throws Exception {
        openSite("PUBLIC");
        MediaAlbum album = album(clan);
        MediaAsset first = asset(album, "First post cover");
        MediaAsset second = asset(album, "Second post attachment");
        JsonNode firstPost = draft("first-post", first, true);
        JsonNode secondPost = draft("second-post", second, false);
        publishPost(firstPost);
        publishPost(secondPost);
        when(storage.mediaAssetDownload(first.getFileUrl(), owner.getId())).thenReturn(signature("first"));
        when(storage.mediaAssetDownload(second.getFileUrl(), owner.getId())).thenReturn(signature("second"));
        var before = protectedState();

        assertThat(download("first-post", first.getId(), null, 200).at("/data/url").asText())
                .isEqualTo("https://signed.invalid/first");
        assertThat(download("second-post", second.getId(), null, 200).at("/data/url").asText())
                .isEqualTo("https://signed.invalid/second");
        assertThat(download("first-post", second.getId(), null, 404).path("errorCode").asText())
                .isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(download("second-post", first.getId(), null, 404).path("errorCode").asText())
                .isEqualTo("RESOURCE_NOT_FOUND");
        verify(storage).mediaAssetDownload(first.getFileUrl(), owner.getId());
        verify(storage).mediaAssetDownload(second.getFileUrl(), owner.getId());
        verifyNoMoreInteractions(storage);
        assertThat(protectedState()).isEqualTo(before);
    }
    @ParameterizedTest
    @ValueSource(strings = {"no-album", "foreign-album", "null-url", "blank-url", "unsigned"})
    void previouslySharedAttachmentCannotFallBackToAnUnboundOrUnsignedStorageUrl(String defect) throws Exception {
        openSite("PUBLIC");
        MediaAsset shared = asset(album(clan), "Originally valid image");
        publishPost(draft("retained-link", shared, false));
        when(storage.mediaAssetDownload(shared.getFileUrl(), owner.getId())).thenReturn(signature("before-change"));
        assertThat(download("retained-link", shared.getId(), null, 200).at("/data/url").asText())
                .isEqualTo("https://signed.invalid/before-change");
        clearInvocations(storage);
        when(storage.mediaAssetDownload(shared.getFileUrl(), owner.getId())).thenReturn(null);
        if (!defect.equals("unsigned")) {
            MediaAlbum foreign = defect.equals("foreign-album") ? album(newClan(owner)) : null;
            tx(() -> {
                MediaAsset current = em.find(MediaAsset.class, shared.getId());
                switch (defect) {
                    case "no-album" -> current.setAlbum(null);
                    case "foreign-album" -> current.setAlbum(foreign);
                    case "null-url" -> current.setFileUrl(null);
                    case "blank-url" -> current.setFileUrl("  ");
                    default -> throw new IllegalArgumentException(defect);
                }
            });
        }
        var before = protectedState();

        JsonNode denied = download("retained-link", shared.getId(), null, 404);
        assertThat(denied.path("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(denied.toString()).doesNotContain(shared.getFileUrl(), "albumId", "fileUrl", "uploaderId");
        assertThat(postAssets.findByPostId(jdbc.queryForObject(
                "select id from posts where website_id=? and slug='retained-link'", Long.class, websiteId)))
                .extracting(link -> link.getAsset().getId()).containsExactly(shared.getId());
        if (defect.equals("unsigned")) {
            verify(storage).mediaAssetDownload(shared.getFileUrl(), owner.getId());
            verifyNoMoreInteractions(storage);
        } else {
            verifyNoInteractions(storage);
        }
        assertThat(protectedState()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"code-revoked", "post-hidden", "website-private"})
    void revocationStopsSubsequentGuestFileSigningWhileKeepingPostAndGrantHistory(String revocation) throws Exception {
        openSite("PROTECTED");
        MediaAsset shared = asset(album(clan), "Protected attachment");
        JsonNode post = publishPost(draft("protected-file", shared, false));
        JsonNode accessCode = code(2);
        String token = exchange(accessCode).path("accessToken").asText();
        when(storage.mediaAssetDownload(shared.getFileUrl(), owner.getId())).thenReturn(signature("protected"));
        assertThat(download("protected-file", shared.getId(), token, 200).at("/data/url").asText())
                .isEqualTo("https://signed.invalid/protected");
        switch (revocation) {
            case "code-revoked" -> {
                long codeId = accessCode.at("/metadata/id").asLong();
                send(owner, "POST", web() + "/access-codes/" + codeId + "/revoke",
                        Map.of("version", codes.findById(codeId).orElseThrow().getVersion()), 200);
            }
            case "post-hidden" -> send(owner, "POST", web() + "/posts/" + post.path("id").asLong() + "/hide",
                    Map.of("version", post.path("version").asLong()), 200);
            case "website-private" -> {
                JsonNode unpublished = send(owner, "POST", web() + "/unpublish", Map.of(
                        "version", websites.findById(websiteId).orElseThrow().getVersion()), 200).path("data");
                JsonNode privateSite = send(owner, "PATCH", web(), Map.of(
                        "version", unpublished.path("version").asLong(), "visibility", "PRIVATE"), 200).path("data");
                JsonNode republished = publish(privateSite);
                assertThat(republished.path("visibility").asText()).isEqualTo("PRIVATE");
                assertThat(republished.path("isPublished").asBoolean()).isTrue();
            }
            default -> throw new IllegalArgumentException(revocation);
        }
        var afterRevocation = protectedState();

        assertThat(download("protected-file", shared.getId(), token, 404).path("errorCode").asText())
                .isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(postAssets.findByPostId(post.path("id").asLong())).extracting(link -> link.getAsset().getId())
                .containsExactly(shared.getId());
        assertThat(jdbc.queryForObject("select count(*) from website_access_grants where website_id=?", Long.class, websiteId))
                .isEqualTo(1);
        verify(storage, times(1)).mediaAssetDownload(shared.getFileUrl(), owner.getId());
        verifyNoMoreInteractions(storage);
        assertThat(protectedState()).isEqualTo(afterRevocation);
    }
    @ParameterizedTest
    @ValueSource(strings = {"foreign-clan", "missing-size", "invalid-mime", "blank-url"})
    void rejectedAttachmentReplacementKeepsOriginalPostLinksAssetsVersionAndAudit(String defect) throws Exception {
        openSite("PUBLIC");
        MediaAlbum currentAlbum = album(clan);
        MediaAsset old = asset(currentAlbum, "Retained original");
        JsonNode post = draft("retained-draft", old, true);
        MediaAsset candidate = asset(defect.equals("foreign-clan") ? album(newClan(owner)) : currentAlbum, "Rejected candidate");
        switch (defect) {
            case "missing-size" -> candidate.setFileSize(null);
            case "invalid-mime" -> candidate.setMimeType("text/html");
            case "blank-url" -> candidate.setFileUrl("  ");
            case "foreign-clan" -> { }
            default -> throw new IllegalArgumentException(defect);
        }
        assets.saveAndFlush(candidate);
        var before = protectedState();

        JsonNode rejected = send(owner, "PATCH", web() + "/posts/" + post.path("id").asLong(),
                replacement(post, candidate), 400);
        assertThat(rejected.path("errorCode").asText()).isEqualTo("WEBSITE_INVALID_REQUEST");
        assertThat(rejected.has("data")).isFalse();
        assertThat(protectedState()).isEqualTo(before);
        verifyNoInteractions(storage);
    }

    @Test
    void missingAssetAfterLinkDeleteAndFlushRollsBackPostAndLinksBeforeSuccessfulRetry() throws Exception {
        openSite("PUBLIC");
        MediaAlbum album = album(clan);
        MediaAsset old = asset(album, "Old retained image");
        MediaAsset next = asset(album, "Replacement image");
        JsonNode post = draft("rollback-post", old, true);
        long postId = post.path("id").asLong();
        long originalVersion = post.path("version").asLong();
        Map<String, Object> replacement = replacement(post, next);
        var before = protectedState();
        AtomicBoolean injectMissingAsset = new AtomicBoolean(true);
        AtomicBoolean observedFlushedChange = new AtomicBoolean(false);
        doAnswer(call -> {
            if (injectMissingAsset.compareAndSet(true, false)) {
                assertThat(jdbc.queryForObject("select title from posts where id=?", String.class, postId)).isEqualTo("Replacement title");
                assertThat(jdbc.queryForObject("select content from posts where id=?", String.class, postId)).isEqualTo("Replacement reviewed body");
                assertThat(jdbc.queryForObject("select version from posts where id=?", Long.class, postId)).isEqualTo(originalVersion + 1);
                assertThat(jdbc.queryForObject("select cover_asset_id from posts where id=?", Long.class, postId)).isNull();
                assertThat(jdbc.queryForObject("select count(*) from website_post_assets where post_id=?", Long.class, postId)).isZero();
                observedFlushedChange.set(true);
                return List.of();
            }
            return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
        }).when(assets).findAllById(any());

        JsonNode failed = send(owner, "PATCH", web() + "/posts/" + postId, replacement, 400);
        assertThat(failed.path("errorCode").asText()).isEqualTo("WEBSITE_INVALID_REQUEST");
        assertThat(failed.has("data")).isFalse();
        assertThat(observedFlushedChange).isTrue();
        assertThat(protectedState()).isEqualTo(before);
        assertThat(postAssets.findByPostId(postId)).extracting(link -> link.getAsset().getId()).containsExactly(old.getId());

        JsonNode retried = send(owner, "PATCH", web() + "/posts/" + postId, replacement, 200).path("data");
        assertThat(retried.path("title").asText()).isEqualTo("Replacement title");
        assertThat(retried.path("content").asText()).isEqualTo("Replacement reviewed body");
        assertThat(retried.path("version").asLong()).isEqualTo(originalVersion + 1);
        assertThat(retried.path("status").asText()).isEqualTo("DRAFT");
        assertThat(retried.hasNonNull("coverAssetId")).isFalse();
        assertThat(retried.at("/blocks/0/assetId").asLong()).isEqualTo(next.getId());
        assertThat(postAssets.findByPostId(postId)).extracting(link -> link.getAsset().getId()).containsExactly(next.getId());
        assertThat(jdbc.queryForObject("select count(*) from audit_logs where entity_type='POST' and entity_id=? and action='POST_UPDATE'",
                Long.class, postId)).isEqualTo(1);
        assertThat(protectedState().get("assets")).isEqualTo(before.get("assets"));
        assertThat(protectedState().get("website")).isEqualTo(before.get("website"));
        verifyNoInteractions(storage);
    }

    private void openSite(String visibility) throws Exception {
        websiteId = site(visibility).path("id").asLong();
    }

    private MediaAlbum album(Clan scope) {
        return albums.saveAndFlush(MediaAlbum.builder().clan(scope).name("Private source album").build());
    }

    private MediaAsset asset(MediaAlbum album, String caption) {
        return assets.saveAndFlush(MediaAsset.builder().album(album).uploader(owner).caption(caption).mediaType(MediaType.IMAGE)
                .mimeType("image/png").fileSize(500L)
                .fileUrl("https://private-source.invalid/media/" + owner.getId() + "/" + caption.replace(' ', '-') + ".png").build());
    }

    private JsonNode draft(String postSlug, MediaAsset asset, boolean cover) throws Exception {
        Map<String, Object> request = new HashMap<>();
        request.put("slug", postSlug);
        request.put("title", "Original title");
        request.put("content", "Original reviewed body");
        request.put("blocks", List.of(Map.of("type", "IMAGE", "assetId", asset.getId(), "caption", "Reviewed image")));
        if (cover) {
            request.put("coverAssetId", asset.getId());
        }
        return send(owner, "POST", web() + "/posts", request, 201).path("data");
    }

    private JsonNode publishPost(JsonNode post) throws Exception {
        return send(owner, "POST", web() + "/posts/" + post.path("id").asLong() + "/publish",
                Map.of("version", post.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200).path("data");
    }

    private Map<String, Object> replacement(JsonNode post, MediaAsset next) {
        Map<String, Object> body = new HashMap<>();
        body.put("version", post.path("version").asLong());
        body.put("title", "Replacement title");
        body.put("content", "Replacement reviewed body");
        body.put("coverAssetId", null);
        body.put("blocks", List.of(Map.of("type", "IMAGE", "assetId", next.getId(), "caption", "Replacement caption")));
        return body;
    }

    private JsonNode download(String postSlug, long assetId, String token, int status) throws Exception {
        return guestCall("GET", "/posts/" + postSlug + "/media/" + assetId + "/download", token, null, status);
    }

    private PrivateMediaFileResponse signature(String suffix) {
        return new PrivateMediaFileResponse("https://signed.invalid/" + suffix, "GET", Instant.parse("2026-12-13T12:00:00Z"), Map.of());
    }

    private Map<String, List<Map<String, Object>>> protectedState() {
        Map<String, List<Map<String, Object>>> state = new LinkedHashMap<>();
        state.put("website", jdbc.queryForList("select * from clan_websites where id=?", websiteId));
        state.put("posts", jdbc.queryForList("select * from posts where website_id=? order by id", websiteId));
        state.put("links", jdbc.queryForList("select * from website_post_assets where post_id in (select id from posts where website_id=?) order by id", websiteId));
        state.put("assets", jdbc.queryForList("select * from media_assets where uploader_id=? order by id", owner.getId()));
        state.put("albums", jdbc.queryForList("select * from media_albums where id in (select album_id from media_assets where uploader_id=?) order by id", owner.getId()));
        state.put("uploads", jdbc.queryForList("select * from website_media_uploads where website_id=? order by id", websiteId));
        state.put("codes", jdbc.queryForList("select * from access_codes where website_id=? order by id", websiteId));
        state.put("grants", jdbc.queryForList("select * from website_access_grants where website_id=? order by id", websiteId));
        state.put("audit", jdbc.queryForList("select * from audit_logs where entity_type='POST' and entity_id in (select id from posts where website_id=?) order by id", websiteId));
        return state;
    }
}
