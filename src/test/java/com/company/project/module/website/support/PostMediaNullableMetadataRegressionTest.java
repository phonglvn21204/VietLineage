package com.company.project.module.website.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.media.support.MediaReadAccess;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.dto.response.PostBlockResponse;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.entity.WebsiteMediaUpload;
import com.company.project.module.website.enums.PostBlockType;
import com.company.project.module.website.enums.PostStatus;
import com.company.project.module.website.enums.WebsiteMediaUploadStatus;
import com.company.project.module.website.mapper.PostMapper;
import com.company.project.module.website.repository.WebsiteMediaUploadRepository;
import com.company.project.module.website.repository.WebsitePostAssetRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Stored-JSON read boundary, including legacy metadata that the schema can retain. This does not
 * claim that deleting an attachment through the current API bypasses its post-asset foreign keys.
 */
@ExtendWith(MockitoExtension.class)
class PostMediaNullableMetadataRegressionTest {
    private static final String SOURCE_KEY = "website-media/private-source-key-must-not-escape";
    private static final String SEALED_KEY = "website-media/private-sealed-key-must-not-escape";
    private static final String RAW_URL = "https://storage.invalid/private-original-file.png";
    private static final String STORED_BLOCKS = """
            [
              {"type":"TEXT","text":"Opening paragraph"},
              {"type":"IMAGE","assetId":100,"caption":"Retained attachment caption"},
              {"type":"FILE","assetId":101,"caption":"Verified attachment caption"},
              {"type":"TEXT","text":"Closing paragraph"}
            ]
            """;
    @Mock private MediaAssetRepository assets;
    @Mock private MediaReadAccess mediaReadAccess;
    @Mock private WebsiteMediaUploadRepository uploads;
    @Mock private WebsitePostAssetRepository postAssets;
    @Mock private StorageService storage;
    private final ObjectMapper json = new ObjectMapper();
    private PostMediaSupport support;
    private Post post;
    private ClanWebsite website;
    private User author;

    @BeforeEach
    void setup() {
        author = User.builder().id(7L).build();
        website = ClanWebsite.builder().id(10L).clan(Clan.builder().id(1L).owner(author).build()).build();
        post = Post.builder().id(20L).website(website).author(author).slug("retained-media-post")
                .title("Retained article title").content("Retained article body").status(PostStatus.DRAFT)
                .version(4L).contentBlocksJson(STORED_BLOCKS).build();
        support = new PostMediaSupport(assets, mediaReadAccess, uploads, postAssets, storage,
                Mappers.getMapper(PostMapper.class));
        lenient().when(assets.isReadable(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyBoolean())).thenReturn(true);
    }

    @ParameterizedTest
    @CsvSource({"MISSING_ASSET,MANAGEMENT", "MISSING_ASSET,CONTENT",
            "NULL_FILE_SIZE,MANAGEMENT", "NULL_FILE_SIZE,CONTENT"})
    void storedBlocksRemainReadableWhenAttachmentSizeCannotBeRecovered(MetadataState metadata, ResponseView view)
            throws Exception {
        MediaAsset legacy = MediaAsset.builder().id(100L).mediaType(MediaType.IMAGE)
                .mimeType("image/png").fileSize(null).fileUrl(RAW_URL).uploader(author).build();
        MediaAsset verifiedAsset = MediaAsset.builder().id(101L).mediaType(MediaType.DOCUMENT)
                .mimeType("application/pdf").fileSize(128L).build();
        WebsiteMediaUpload verified = WebsiteMediaUpload.builder().id(30L).website(website)
                .asset(verifiedAsset).uploader(author).status(WebsiteMediaUploadStatus.VERIFIED)
                .fileName("record.pdf").fileSize(128L).contentType("application/pdf")
                .expiresAt(Instant.parse("2026-12-13T12:00:00Z"))
                .sourceKey(SOURCE_KEY).sealedKey(SEALED_KEY).build();
        Set<Long> ids = Set.of(100L, 101L);
        when(assets.findAllById(ids)).thenReturn(metadata == MetadataState.MISSING_ASSET
                ? List.of(verifiedAsset) : List.of(legacy, verifiedAsset));
        when(uploads.findByAssetIdInAndWebsiteIdAndStatus(ids, website.getId(), WebsiteMediaUploadStatus.VERIFIED))
                .thenReturn(List.of(verified));

        List<PostBlockResponse> blocks;
        String serialized;
        if (view == ResponseView.MANAGEMENT) {
            var result = support.toManagementResponse(post);
            assertThat(result.id()).isEqualTo(post.getId());
            assertThat(result.websiteId()).isEqualTo(website.getId());
            assertThat(result.authorId()).isEqualTo(author.getId());
            assertThat(result.version()).isEqualTo(4L);
            assertThat(result.title()).isEqualTo("Retained article title");
            assertThat(result.content()).isEqualTo("Retained article body");
            blocks = result.blocks();
            serialized = json.writeValueAsString(result);
        } else {
            var result = support.toContentResponse(post);
            assertThat(result.slug()).isEqualTo("retained-media-post");
            assertThat(result.title()).isEqualTo("Retained article title");
            assertThat(result.content()).isEqualTo("Retained article body");
            blocks = result.blocks();
            serialized = json.writeValueAsString(result);
        }

        PostBlockResponse opening = new PostBlockResponse(
                PostBlockType.TEXT, "Opening paragraph", null, null, null, null, null);
        PostBlockResponse file = new PostBlockResponse(
                PostBlockType.FILE, null, 101L, "Verified attachment caption",
                "application/pdf", 128L, "record.pdf");
        PostBlockResponse closing = new PostBlockResponse(
                PostBlockType.TEXT, "Closing paragraph", null, null, null, null, null);
        if (metadata == MetadataState.MISSING_ASSET) {
            assertThat(blocks).containsExactly(opening, file, closing);
        } else {
            assertThat(blocks).containsExactly(
                    opening,
                    new PostBlockResponse(PostBlockType.IMAGE, null, 100L, "Retained attachment caption",
                            "image/png", null, null),
                    file,
                    closing);
        }
        assertThat(serialized).doesNotContain(SOURCE_KEY, SEALED_KEY, RAW_URL, "sourceKey", "sealedKey", "fileUrl");
        assertThat(post.getContentBlocksJson()).isEqualTo(STORED_BLOCKS);
        assertThat(post.getVersion()).isEqualTo(4L);
        assertThat(legacy.getFileSize()).isNull();
        verify(assets).findAllById(ids);
        verify(uploads).findByAssetIdInAndWebsiteIdAndStatus(ids, website.getId(), WebsiteMediaUploadStatus.VERIFIED);
        verifyNoMoreInteractions(uploads);
        verifyNoInteractions(storage, postAssets);
    }

    private enum MetadataState { MISSING_ASSET, NULL_FILE_SIZE }

    private enum ResponseView { MANAGEMENT, CONTENT }
}
