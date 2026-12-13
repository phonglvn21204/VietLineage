package com.company.project.module.website;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAlbumRepository;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.support.WebsiteMediaPolicy;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.entity.WebsiteAccessBudget;
import com.company.project.module.website.enums.PostStatus;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.repository.PostRepository;
import com.company.project.module.website.repository.WebsiteAccessBudgetRepository;
import com.company.project.module.website.repository.WebsitePostAssetRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@SpringBootTest(properties = {
        "app.website.sharing.enabled=true",
        "app.website.sharing.limiter-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.website.sharing.public-enabled=true"
})
class WebsitePostMediaIntegrationTest extends EventIntegrationFixture {
    @Autowired private PostRepository posts;
    @Autowired private WebsitePostAssetRepository postAssets;
    @Autowired private MediaAssetRepository mediaAssets;
    @Autowired private MediaAlbumRepository albums;
    @Autowired private WebsiteAccessBudgetRepository budgets;

    private String web;
    private String websiteSlug;

    @BeforeEach
    void websiteFixture() throws Exception {
        tx(() -> {
            for (int id = 0; id <= 128; id++) {
                var row = budgets.findById(id).orElseGet(WebsiteAccessBudget::new);
                row.setId(id);
                row.setAttempts(0);
                row.setWindowStart(null);
                budgets.save(row);
            }
            budgets.flush();
        });
        websiteSlug = "media-site-" + UUID.randomUUID();
        web = "/api/v1/clans/" + clan.getId() + "/website";
        send(owner, "POST", web, Map.of("slug", websiteSlug, "title", "Media site", "description", "Media site"), 201);

        when(storage.websiteMediaUpload(anyString(), anyString(), anyLong())).thenAnswer(call ->
                new PrivateMediaFileResponse(
                        "https://private.invalid/upload",
                        "PUT",
                        Instant.now().plusSeconds(300),
                        Map.of("content-type", call.getArgument(1))));
        when(storage.sealWebsiteMedia(anyString(), anyString(), anyString(), anyLong()))
                .thenAnswer(call -> call.getArgument(1));
        when(storage.websiteMediaDownload(anyString(), anyString(), anyBoolean())).thenAnswer(call ->
                new PrivateMediaFileResponse(
                        "https://private.invalid/download?inline=" + call.getArgument(2),
                        "GET",
                        Instant.now().plusSeconds(60),
                        Map.of()));
    }

    @AfterEach
    void clearMockStorageInvocations() {
        clearInvocations(storage);
    }

    private long uploadAndFinalize(User actor, String fileName, String contentType, long fileSize) throws Exception {
        JsonNode ticket = send(actor, "POST", web + "/media/uploads", Map.of(
                "fileName", fileName,
                "contentType", contentType,
                "fileSize", fileSize), 201).path("data");
        long uploadId = ticket.path("uploadId").asLong();
        JsonNode finalized = send(actor, "POST", web + "/media/uploads/" + uploadId + "/finalize", null, 200).path("data");
        return finalized.path("assetId").asLong();
    }

    private JsonNode publishSite() throws Exception {
        JsonNode w = send(owner, "GET", web, null, 200).path("data");
        return send(owner, "POST", web + "/publish", Map.of(
                "version", w.path("version").asLong(),
                "acknowledgeAudienceDisclosure", true), 200).path("data");
    }

    @Test
    void uploadFinalizeCoverAndBlocksWorkWithLifecycleAndMemberAcl() throws Exception {
        long coverId = uploadAndFinalize(owner, "cover.jpg", "image/jpeg", 2048);
        long imgId = uploadAndFinalize(owner, "photo.webp", "image/webp", 4096);
        long videoId = uploadAndFinalize(owner, "clip.mp4", "video/mp4", 102400);
        long pdfId = uploadAndFinalize(owner, "gia-pha.pdf", "application/pdf", 8192);
        long unusedAssetId = uploadAndFinalize(owner, "unused.png", "image/png", 1024);

        // Non-owner cannot upload or preview owner assets.
        send(reader, "POST", web + "/media/uploads", Map.of(
                "fileName", "x.png", "contentType", "image/png", "fileSize", 100), 403);
        send(reader, "GET", web + "/media/" + coverId + "/download", null, 403);

        JsonNode created = send(owner, "POST", web + "/posts", Map.of(
                "slug", "bai-da-phuong-tien",
                "title", "Lễ giỗ tổ",
                "excerpt", "Có ảnh, video và PDF",
                "coverAssetId", coverId,
                "blocks", List.of(
                        Map.of("type", "TEXT", "text", "Đoạn mở đầu"),
                        Map.of("type", "IMAGE", "assetId", imgId, "caption", "Ảnh nhà thờ họ"),
                        Map.of("type", "VIDEO", "assetId", videoId, "caption", "Phim tư liệu"),
                        Map.of("type", "FILE", "assetId", pdfId, "caption", "Văn khấn PDF"))), 201).path("data");

        long postId = created.path("id").asLong();
        assertThat(created.path("coverAssetId").asLong()).isEqualTo(coverId);
        assertThat(created.path("blocks")).hasSize(4);
        assertThat(created.path("blocks").get(3).path("fileName").asText()).isEqualTo("gia-pha.pdf");
        assertThat(created.path("blocks").get(3).path("mimeType").asText()).isEqualTo("application/pdf");
        assertThat(postAssets.findByPostId(postId)).hasSize(4);

        // Owner can preview draft media, member cannot read draft post or download its media.
        send(owner, "GET", web + "/posts/" + postId + "/media/" + pdfId + "/download", null, 200);
        send(reader, "GET", web + "/content/posts/bai-da-phuong-tien", null, 404);
        send(reader, "GET", web + "/content/posts/bai-da-phuong-tien/media/" + pdfId + "/download", null, 404);

        // Publish post and website -> member can read post and download ONLY assets in that post.
        JsonNode published = send(owner, "POST", web + "/posts/" + postId + "/publish", Map.of(
                "version", 0, "acknowledgeAudienceDisclosure", true), 200).path("data");
        assertThat(published.path("version").asLong()).isEqualTo(1);
        publishSite();

        JsonNode memberPost = send(reader, "GET", web + "/content/posts/bai-da-phuong-tien", null, 200).path("data");
        assertThat(memberPost.path("coverAssetId").asLong()).isEqualTo(coverId);
        assertThat(memberPost.path("blocks")).hasSize(4);
        assertThat(memberPost.toString()).doesNotContain("sealedKey", "sourceKey", "website-media", "uploader", "albumId");

        assertThat(send(reader, "GET", web + "/content/posts/bai-da-phuong-tien/media/" + coverId + "/download", null, 200)
                .at("/data/url").asText()).contains("inline=true");
        assertThat(send(reader, "GET", web + "/content/posts/bai-da-phuong-tien/media/" + pdfId + "/download?disposition=attachment", null, 200)
                .at("/data/url").asText()).contains("inline=false");

        // Unattached website asset and outsider are denied.
        send(reader, "GET", web + "/content/posts/bai-da-phuong-tien/media/" + unusedAssetId + "/download", null, 404);
        send(newUser(), "GET", web + "/content/posts/bai-da-phuong-tien/media/" + imgId + "/download", null, 404);

        // Hide post -> member stops receiving download links immediately.
        JsonNode hidden = send(owner, "POST", web + "/posts/" + postId + "/hide", Map.of("version", 1), 200).path("data");
        send(reader, "GET", web + "/content/posts/bai-da-phuong-tien/media/" + imgId + "/download", null, 404);

        // Edit hidden post: remove video, clear cover -> stale version rejected (409), valid edit moves to DRAFT.
        send(owner, "PATCH", web + "/posts/" + postId, Map.of("version", 1, "title", "Stale"), 409);
        Map<String, Object> updateBody = new HashMap<>();
        updateBody.put("version", hidden.path("version").asLong());
        updateBody.put("coverAssetId", null);
        updateBody.put("blocks", List.of(
                Map.of("type", "TEXT", "text", "Nội dung mới"),
                Map.of("type", "IMAGE", "assetId", imgId)));
        JsonNode updated = send(owner, "PATCH", web + "/posts/" + postId, updateBody, 200).path("data");
        assertThat(updated.path("status").asText()).isEqualTo("DRAFT");
        assertThat(updated.path("coverAssetId").isMissingNode()).isTrue();
        assertThat(postAssets.findByPostId(postId)).hasSize(1);

        // Re-publish -> removed cover & video are no longer downloadable via post.
        send(owner, "POST", web + "/posts/" + postId + "/publish", Map.of(
                "version", updated.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200);
        send(reader, "GET", web + "/content/posts/bai-da-phuong-tien/media/" + imgId + "/download", null, 200);
        send(reader, "GET", web + "/content/posts/bai-da-phuong-tien/media/" + coverId + "/download", null, 404);
        send(reader, "GET", web + "/content/posts/bai-da-phuong-tien/media/" + videoId + "/download", null, 404);
    }

    @Test
    void validationRejectsBadUploadsWrongBlockTypesForeignAssetsAndKeepsAlbumPrivate() throws Exception {
        // Unsupported MIME, oversize video, bad filename.
        send(owner, "POST", web + "/media/uploads", Map.of(
                "fileName", "bad.html", "contentType", "text/html", "fileSize", 100), 400);
        send(owner, "POST", web + "/media/uploads", Map.of(
                "fileName", "big.mp4", "contentType", "video/mp4", "fileSize", WebsiteMediaPolicy.MAX_VIDEO_BYTES + 1), 400);
        send(owner, "POST", web + "/media/uploads", Map.of(
                "fileName", "../secret.png", "contentType", "image/png", "fileSize", 100), 400);

        long pdfId = uploadAndFinalize(owner, "doc.pdf", "application/pdf", 1000);
        long imgId = uploadAndFinalize(owner, "img.png", "image/png", 1000);

        // Pending upload cannot be attached before finalize.
        long pendingUploadId = send(owner, "POST", web + "/media/uploads", Map.of(
                "fileName", "pending.png", "contentType", "image/png", "fileSize", 100), 201).at("/data/uploadId").asLong();
        doReturn("unexpected-key").when(storage).sealWebsiteMedia(anyString(), anyString(), anyString(), anyLong());
        send(owner, "POST", web + "/media/uploads/" + pendingUploadId + "/finalize", null, 409);

        // Non-IMAGE cover rejected; mismatched block type rejected; empty blocks rejected; too many media blocks rejected.
        send(owner, "POST", web + "/posts", Map.of(
                "slug", "bad-cover", "title", "Bad", "coverAssetId", pdfId, "content", "Text"), 400);
        send(owner, "POST", web + "/posts", Map.of(
                "slug", "bad-block-type", "title", "Bad", "blocks", List.of(Map.of("type", "IMAGE", "assetId", pdfId))), 400);
        send(owner, "POST", web + "/posts", Map.of(
                "slug", "empty-blocks", "title", "Bad", "blocks", List.of()), 400);

        List<Map<String, Object>> sixteenImages = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            sixteenImages.add(Map.of("type", "IMAGE", "assetId", imgId));
        }
        send(owner, "POST", web + "/posts", Map.of(
                "slug", "too-many-media", "title", "Bad", "blocks", sixteenImages), 400);

        // Foreign clan album asset cannot be attached to this website.
        Clan otherClan = newClan(owner);
        MediaAlbum foreignAlbum = albums.saveAndFlush(MediaAlbum.builder().clan(otherClan).name("Other clan").build());
        MediaAsset foreignAsset = mediaAssets.saveAndFlush(MediaAsset.builder()
                .album(foreignAlbum)
                .uploader(owner)
                .mediaType(MediaType.IMAGE)
                .mimeType("image/png")
                .fileSize(500L)
                .fileUrl("https://cdn.invalid/media/" + owner.getId() + "/2026-11/" + UUID.randomUUID() + ".png")
                .build());
        send(owner, "POST", web + "/posts", Map.of(
                "slug", "foreign-asset", "title", "Foreign", "coverAssetId", foreignAsset.getId(), "content", "Text"), 400);

        // Same-clan album asset: inserting ONE photo into a post does NOT expose the whole album.
        MediaAlbum sameClanAlbum = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Secret album").build());
        MediaAsset publicPostPhoto = mediaAssets.saveAndFlush(MediaAsset.builder()
                .album(sameClanAlbum)
                .uploader(owner)
                .mediaType(MediaType.IMAGE)
                .mimeType("image/png")
                .fileSize(500L)
                .fileUrl("https://cdn.invalid/media/" + owner.getId() + "/2026-11/" + UUID.randomUUID() + ".png")
                .build());
        MediaAsset unsharedAlbumPhoto = mediaAssets.saveAndFlush(MediaAsset.builder()
                .album(sameClanAlbum)
                .uploader(owner)
                .mediaType(MediaType.IMAGE)
                .mimeType("image/png")
                .fileSize(500L)
                .fileUrl("https://cdn.invalid/media/" + owner.getId() + "/2026-11/" + UUID.randomUUID() + ".png")
                .build());
        when(storage.mediaAssetDownload(anyString(), anyLong())).thenReturn(
                new PrivateMediaFileResponse("https://private.invalid/album-item", "GET", Instant.now().plusSeconds(60), Map.of()));

        JsonNode w = send(owner, "GET", web, null, 200).path("data");
        w = send(owner, "PATCH", web, Map.of("version", w.path("version").asLong(), "visibility", "PUBLIC"), 200).path("data");
        send(owner, "POST", web + "/publish", Map.of(
                "version", w.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200);

        JsonNode created = send(owner, "POST", web + "/posts", Map.of(
                "slug", "album-single-photo",
                "title", "Album single photo",
                "blocks", List.of(Map.of("type", "IMAGE", "assetId", publicPostPhoto.getId()))), 201).path("data");
        send(owner, "POST", web + "/posts/" + created.path("id").asLong() + "/publish", Map.of(
                "version", 0, "acknowledgeAudienceDisclosure", true), 200);

        // Public guest can download the one shared photo, NEVER the other photo in the same album.
        String guestUrl = "/api/v1/public/clan-websites/" + websiteSlug + "/posts/album-single-photo";
        assertThat(mvc.perform(get(guestUrl + "/media/" + publicPostPhoto.getId() + "/download"))
                .andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(mvc.perform(get(guestUrl + "/media/" + unsharedAlbumPhoto.getId() + "/download"))
                .andReturn().getResponse().getStatus()).isEqualTo(404);
        assertThat(mvc.perform(get(guestUrl)).andReturn().getResponse().getContentAsString())
                .doesNotContain("Secret album", "albumId");
        tx(() -> {
            var profile = members.findById(member.getId()).orElseThrow();
            profile.getMediaAssets().add(publicPostPhoto);
            profile.setArchived(true);
        });
        assertThat(mvc.perform(get(guestUrl + "/media/" + publicPostPhoto.getId() + "/download"))
                .andReturn().getResponse().getStatus()).isEqualTo(404);
        JsonNode afterArchive = json.readTree(mvc.perform(get(guestUrl))
                .andReturn().getResponse().getContentAsString());
        assertThat(afterArchive.at("/data/blocks").size()).isZero();
        String managementUrl = web + "/posts/" + created.path("id").asLong();
        assertThat(send(owner, "GET", managementUrl, null, 200).at("/data/blocks")).hasSize(1);
        tx(() -> members.findById(member.getId()).orElseThrow().setErasurePending(true));
        assertThat(send(owner, "GET", managementUrl, null, 200).at("/data/blocks")).isEmpty();
        send(owner, "POST", web + "/posts", Map.of(
                "slug", "erased-photo", "title", "Cannot attach erased profile media",
                "blocks", List.of(Map.of("type", "IMAGE", "assetId", publicPostPhoto.getId()))), 404);
    }

    @Test
    void legacyTextPostsRemainReadableAfterUpgrade() throws Exception {
        Post legacy = posts.saveAndFlush(Post.builder()
                .website(em.find(com.company.project.module.website.entity.ClanWebsite.class,
                        send(owner, "GET", web, null, 200).at("/data/id").asLong()))
                .author(owner)
                .slug("legacy-text")
                .title("Legacy text")
                .content("Plain text only")
                .status(PostStatus.DRAFT)
                .build());
        JsonNode hidden = send(owner, "POST", web + "/posts/" + legacy.getId() + "/publish", Map.of(
                "version", 0, "acknowledgeAudienceDisclosure", true), 200).path("data");
        assertThat(hidden.path("coverAssetId").isMissingNode()).isTrue();
        assertThat(hidden.path("blocks").isMissingNode()).isTrue();
        publishSite();
        JsonNode read = send(reader, "GET", web + "/content/posts/legacy-text", null, 200).path("data");
        assertThat(read.path("content").asText()).isEqualTo("Plain text only");
        assertThat(read.path("coverAssetId").isMissingNode()).isTrue();
        assertThat(read.path("blocks").isMissingNode()).isTrue();
    }
}
