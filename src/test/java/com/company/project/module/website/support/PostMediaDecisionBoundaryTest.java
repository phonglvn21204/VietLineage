package com.company.project.module.website.support;

import com.company.project.common.exception.BusinessException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.media.support.MediaReadAccess;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.storage.support.WebsiteMediaPolicy;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.dto.request.PostBlockInput;
import com.company.project.module.website.dto.response.PostBlockResponse;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.entity.WebsiteMediaUpload;
import com.company.project.module.website.entity.WebsitePostAsset;
import com.company.project.module.website.enums.PostBlockType;
import com.company.project.module.website.enums.PostStatus;
import com.company.project.module.website.enums.WebsiteMediaUploadStatus;
import com.company.project.module.website.mapper.PostMapper;
import com.company.project.module.website.repository.WebsiteMediaUploadRepository;
import com.company.project.module.website.repository.WebsitePostAssetRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Repository faults here prove support decisions; persisted rollback is covered by HTTP/H2 tests. */
@ExtendWith(MockitoExtension.class)
class PostMediaDecisionBoundaryTest {
    @Mock private MediaAssetRepository assets;
    @Mock private MediaReadAccess mediaReadAccess;
    @Mock private WebsiteMediaUploadRepository uploads;
    @Mock private WebsitePostAssetRepository postAssets;
    @Mock private StorageService storage;
    @Captor private ArgumentCaptor<List<WebsitePostAsset>> savedLinks;
    private PostMediaSupport support;
    private Clan clan;
    private ClanWebsite website;
    private User uploader;

    @BeforeEach
    void fixture() {
        clan = Clan.builder().id(1L).build();
        website = ClanWebsite.builder().id(10L).clan(clan).build();
        uploader = User.builder().id(7L).build();
        support = new PostMediaSupport(assets, mediaReadAccess, uploads, postAssets, storage,
                Mappers.getMapper(PostMapper.class));
        lenient().when(assets.isReadable(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyBoolean())).thenReturn(true);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void invalidDownloadIdentityNeverReachesStorageOrRepositories(Long id) {
        failure("RESOURCE_NOT_FOUND", HttpStatus.NOT_FOUND, () -> support.resolveDownloadTarget(website, id));
        verifyNoInteractions(assets, uploads, postAssets, storage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "album", "clan", "foreign", "null-url", "blank-url"})
    void downloadRejectsUnboundOrForeignLegacyFilesWithoutSigning(String defect) {
        MediaAsset asset = albumAsset(100L);
        damageBinding(asset, defect);
        when(uploads.findByAssetIdAndWebsiteIdAndStatus(100L, 10L, WebsiteMediaUploadStatus.VERIFIED))
                .thenReturn(Optional.empty());
        when(assets.findById(100L)).thenReturn(defect.equals("missing") ? Optional.empty() : Optional.of(asset));

        failure("RESOURCE_NOT_FOUND", HttpStatus.NOT_FOUND, () -> support.resolveDownloadTarget(website, 100L));

        verifyNoInteractions(storage, postAssets);
        verify(uploads).findByAssetIdAndWebsiteIdAndStatus(100L, 10L, WebsiteMediaUploadStatus.VERIFIED);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void verifiedWebsiteUploadUsesItsSealedObjectAndRequestedDisposition(boolean inline) {
        WebsiteMediaUpload upload = WebsiteMediaUpload.builder().website(website)
                .asset(albumAsset(100L)).sealedKey("website-media/1/sealed.pdf")
                .uploader(uploader).sourceKey("website-media/1/source.pdf").fileName("reviewed.pdf")
                .fileSize(900L).expiresAt(Instant.parse("2026-12-13T12:00:00Z"))
                .contentType("application/pdf").status(WebsiteMediaUploadStatus.VERIFIED).build();
        when(uploads.findByAssetIdAndWebsiteIdAndStatus(100L, 10L, WebsiteMediaUploadStatus.VERIFIED))
                .thenReturn(Optional.of(upload));
        PrivateMediaFileResponse signed = signed("https://signed.invalid/sealed-pdf");
        when(storage.websiteMediaDownload(upload.getSealedKey(), "application/pdf", inline)).thenReturn(signed);

        var target = support.resolveDownloadTarget(website, 100L);
        assertThat(support.signDownload(target, inline)).isSameAs(signed);

        verify(storage).websiteMediaDownload("website-media/1/sealed.pdf", "application/pdf", inline);
        verify(assets).isReadable(100L, false);
        verifyNoInteractions(postAssets);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void clanAlbumDownloadBindsTheOriginalUploaderIncludingLegacyNull(boolean hasUploader) {
        MediaAsset asset = albumAsset(100L);
        asset.setUploader(hasUploader ? uploader : null);
        Long expectedUploader = hasUploader ? uploader.getId() : null;
        when(uploads.findByAssetIdAndWebsiteIdAndStatus(100L, 10L, WebsiteMediaUploadStatus.VERIFIED))
                .thenReturn(Optional.empty());
        when(assets.findById(100L)).thenReturn(Optional.of(asset));
        PrivateMediaFileResponse signed = signed("https://signed.invalid/album-image");
        when(storage.mediaAssetDownload(asset.getFileUrl(), expectedUploader)).thenReturn(signed);

        assertThat(support.signDownload(support.resolveDownloadTarget(website, 100L), false)).isSameAs(signed);
        verify(storage).mediaAssetDownload(asset.getFileUrl(), expectedUploader);
        verifyNoInteractions(postAssets);
    }

    @Test
    void absentAlbumSignatureNeverFallsBackToTheStoredPublicLookingUrl() {
        var target = new PostMediaSupport.ClanAlbumAssetTarget("https://legacy.invalid/private.png", 7L);
        when(storage.mediaAssetDownload(target.fileUrl(), target.uploaderId())).thenReturn(null);
        failure("RESOURCE_NOT_FOUND", HttpStatus.NOT_FOUND, () -> support.signDownload(target, true));
        verify(storage).mediaAssetDownload(target.fileUrl(), 7L);
        verifyNoInteractions(assets, uploads, postAssets);
    }

    @Test
    void missingDownloadTargetCannotProduceAnUnsignedFallback() {
        failure("RESOURCE_NOT_FOUND", HttpStatus.NOT_FOUND, () -> support.signDownload(null, true));
        verifyNoInteractions(storage, assets, uploads, postAssets);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "null-size", "zero-size", "oversize", "mime", "album", "clan", "foreign", "null-url", "blank-url"})
    void attachingLegacyAssetRequiresValidMetadataAndCurrentClanBinding(String defect) {
        MediaAsset asset = albumAsset(100L);
        damageBinding(asset, defect);
        switch (defect) {
            case "null-size" -> asset.setFileSize(null);
            case "zero-size" -> asset.setFileSize(0L);
            case "oversize" -> asset.setFileSize(WebsiteMediaPolicy.MAX_IMAGE_BYTES + 1);
            case "mime" -> asset.setMimeType("text/html");
            default -> { }
        }
        when(assets.findById(100L)).thenReturn(defect.equals("missing") ? Optional.empty() : Optional.of(asset));
        if (Set.of("album", "clan", "foreign", "null-url", "blank-url").contains(defect)) {
            when(uploads.findByAssetIdAndWebsiteIdAndStatus(100L, 10L, WebsiteMediaUploadStatus.VERIFIED))
                    .thenReturn(Optional.empty());
        }

        failure("WEBSITE_INVALID_REQUEST", HttpStatus.BAD_REQUEST, () -> support.resolveCover(website, 100L));
        verifyNoInteractions(storage, postAssets);
    }

    @ParameterizedTest
    @CsvSource({"VIDEO,IMAGE,image/png", "FILE,VIDEO,video/mp4"})
    void blockCannotMisrepresentAnotherMediaKind(PostBlockType block, MediaType media, String mime) {
        MediaAsset asset = albumAsset(100L);
        asset.setMediaType(media);
        asset.setMimeType(mime);
        when(assets.findById(100L)).thenReturn(Optional.of(asset));
        when(uploads.findByAssetIdAndWebsiteIdAndStatus(100L, 10L, WebsiteMediaUploadStatus.VERIFIED))
                .thenReturn(Optional.empty());

        failure("WEBSITE_INVALID_REQUEST", HttpStatus.BAD_REQUEST,
                () -> support.serializeAndValidateBlocks(website, List.of(new PostBlockInput(block, null, 100L, "caption"))));
        verifyNoInteractions(postAssets, storage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "{}", "[{\"type\":\"UNKNOWN\"}]"})
    void malformedStoredBlocksFailAsStateConflictWithoutSigning(String raw) {
        failure("WEBSITE_STATE_CONFLICT", HttpStatus.CONFLICT, () -> support.parseStoredBlocks(raw));
        verifyNoInteractions(assets, uploads, postAssets, storage);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  \n"})
    void legacyTextContentPreservesItsContentAndHasNoInventedMedia(String raw) {
        Post post = post(raw);
        var managed = support.toManagementResponse(post);
        var reader = support.toContentResponse(post);
        assertThat(managed.id()).isEqualTo(20L);
        assertThat(managed.websiteId()).isEqualTo(10L);
        assertThat(managed.authorId()).isEqualTo(7L);
        assertThat(managed.content()).isEqualTo("Retained legacy article");
        assertThat(reader.content()).isEqualTo("Retained legacy article");
        assertThat(managed.blocks()).isNull();
        assertThat(reader.blocks()).isNull();
        assertThat(reader.coverAssetId()).isNull();
        verifyNoInteractions(assets, uploads, postAssets, storage);
    }

    @Test
    void hydrationKeepsBlockOrderAndUsesVerifiedMetadataWithoutLeakingObjectKeys() {
        String raw = "[{\"type\":\"TEXT\",\"text\":\"Opening\"},"
                + "{\"type\":\"IMAGE\",\"assetId\":100,\"caption\":\"Album photo\"},"
                + "{\"type\":\"FILE\",\"assetId\":101,\"caption\":\"Reviewed PDF\"},"
                + "{\"type\":\"IMAGE\",\"assetId\":102,\"caption\":\"Retained missing attachment\"}]";
        MediaAsset album = albumAsset(100L);
        MediaAsset document = albumAsset(101L);
        document.setMimeType("image/png");
        document.setFileSize(4L);
        WebsiteMediaUpload verified = WebsiteMediaUpload.builder().asset(document).website(website)
                .contentType("application/pdf").fileSize(900L).fileName("reviewed.pdf")
                .status(WebsiteMediaUploadStatus.VERIFIED).uploader(uploader)
                .expiresAt(Instant.parse("2026-12-13T12:00:00Z"))
                .sealedKey("do-not-expose-sealed-key").sourceKey("do-not-expose-source-key").build();
        Set<Long> ids = Set.of(100L, 101L, 102L);
        when(assets.findAllById(ids)).thenReturn(List.of(album, document));
        when(uploads.findByAssetIdInAndWebsiteIdAndStatus(ids, 10L, WebsiteMediaUploadStatus.VERIFIED))
                .thenReturn(List.of(verified));

        var result = support.toContentResponse(post(raw));

        assertThat(result.blocks()).containsExactly(
                new PostBlockResponse(PostBlockType.TEXT, "Opening", null, null, null, null, null),
                new PostBlockResponse(PostBlockType.IMAGE, null, 100L, "Album photo", "image/png", 500L, null),
                new PostBlockResponse(PostBlockType.FILE, null, 101L, "Reviewed PDF", "application/pdf", 900L, "reviewed.pdf"));
        assertThat(result.toString()).doesNotContain("do-not-expose-sealed-key", "do-not-expose-source-key");
        verifyNoInteractions(storage, postAssets);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void invalidAssetIdentityCannotBecomePostMembership(Long id) {
        Post post = post(null);
        post.setCoverAsset(albumAsset(100L));
        assertThat(support.postContainsAsset(post, id)).isFalse();
        verifyNoInteractions(assets, uploads, postAssets, storage);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void retainedPostLinkIsCheckedForTheExactPostAndAsset(boolean linked) {
        Post post = post(null);
        when(postAssets.existsByPostIdAndAssetId(20L, 100L)).thenReturn(linked);
        assertThat(support.postContainsAsset(post, 100L)).isEqualTo(linked);
        verify(postAssets).existsByPostIdAndAssetId(20L, 100L);
        verifyNoInteractions(assets, uploads, storage);
    }

    @Test
    void replacingAttachmentsDeduplicatesCoverAndBlocksWithoutDroppingDistinctFiles() {
        MediaAsset cover = albumAsset(100L);
        MediaAsset second = albumAsset(101L);
        Post post = post(null);
        Set<Long> ids = Set.of(100L, 101L);
        when(assets.findAllById(ids)).thenReturn(List.of(second, cover));

        support.syncPostAssets(post, cover, List.of(
                new PostBlockInput(PostBlockType.TEXT, "Opening", null, null),
                new PostBlockInput(PostBlockType.IMAGE, null, 100L, "Cover again"),
                new PostBlockInput(PostBlockType.IMAGE, null, 101L, "Second"),
                new PostBlockInput(PostBlockType.IMAGE, null, 101L, "Second again")));

        InOrder order = inOrder(postAssets, assets);
        order.verify(postAssets).deleteByPostId(20L);
        order.verify(postAssets).flush();
        order.verify(assets).findAllById(ids);
        order.verify(postAssets).saveAllAndFlush(savedLinks.capture());
        assertThat(savedLinks.getValue()).extracting(link -> link.getAsset().getId()).containsExactly(100L, 101L);
        assertThat(savedLinks.getValue()).allSatisfy(link -> assertThat(link.getPost()).isSameAs(post));
        verifyNoInteractions(uploads, storage);
    }

    private MediaAsset albumAsset(Long id) {
        return MediaAsset.builder().id(id).album(MediaAlbum.builder().id(30L).clan(clan).build())
                .uploader(uploader).mediaType(MediaType.IMAGE).mimeType("image/png").fileSize(500L)
                .fileUrl("https://legacy.invalid/media/7/" + id + ".png").build();
    }

    private void damageBinding(MediaAsset asset, String defect) {
        switch (defect) {
            case "album" -> asset.setAlbum(null);
            case "clan" -> asset.getAlbum().setClan(null);
            case "foreign" -> asset.getAlbum().setClan(Clan.builder().id(2L).build());
            case "null-url" -> asset.setFileUrl(null);
            case "blank-url" -> asset.setFileUrl("  ");
            default -> { }
        }
    }

    private Post post(String blocks) {
        return Post.builder().id(20L).website(website).author(uploader).slug("retained-post")
                .title("Retained title").content("Retained legacy article").status(PostStatus.DRAFT)
                .contentBlocksJson(blocks).build();
    }

    private PrivateMediaFileResponse signed(String url) {
        return new PrivateMediaFileResponse(url, "GET", Instant.parse("2026-12-13T12:00:00Z"), Map.of());
    }

    private void failure(String code, HttpStatus status, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class, error -> {
            assertThat(error.getErrorCode()).isEqualTo(code);
            assertThat(error.getHttpStatus()).isEqualTo(status);
        });
    }
}
