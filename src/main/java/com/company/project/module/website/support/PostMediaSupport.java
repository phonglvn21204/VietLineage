package com.company.project.module.website.support;

import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.support.MediaReadAccess;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.storage.support.WebsiteMediaPolicy;
import com.company.project.module.website.dto.request.PostBlockInput;
import com.company.project.module.website.dto.response.PostBlockResponse;
import com.company.project.module.website.dto.response.PostContentResponse;
import com.company.project.module.website.dto.response.PostManagementResponse;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.entity.WebsiteMediaUpload;
import com.company.project.module.website.entity.WebsitePostAsset;
import com.company.project.module.website.enums.PostBlockType;
import com.company.project.module.website.enums.WebsiteMediaUploadStatus;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.mapper.PostMapper;
import com.company.project.module.website.repository.WebsiteMediaUploadRepository;
import com.company.project.module.website.repository.WebsitePostAssetRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Resolves website post media assets, enforces same-website/clan ownership, and hydrates block responses. */
@Component
@RequiredArgsConstructor
public class PostMediaSupport {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<PostBlockInput>> BLOCK_LIST = new TypeReference<>() {
    };

    private final MediaAssetRepository assets;
    private final MediaReadAccess mediaReadAccess;
    private final WebsiteMediaUploadRepository uploads;
    private final WebsitePostAssetRepository postAssets;
    private final StorageService storage;
    private final PostMapper mapper;

    public sealed interface DownloadTarget permits WebsiteSealedTarget, ClanAlbumAssetTarget {
    }

    public record WebsiteSealedTarget(String sealedKey, String contentType) implements DownloadTarget {
    }

    public record ClanAlbumAssetTarget(String fileUrl, Long uploaderId) implements DownloadTarget {
    }

    public MediaAsset resolveCover(ClanWebsite website, Long coverAssetId) {
        if (coverAssetId == null) {
            return null;
        }
        MediaAsset asset = requireOwnedAsset(website, coverAssetId);
        if (asset.getMediaType() != MediaType.IMAGE) {
            throw WebsiteException.invalid();
        }
        return asset;
    }

    public String serializeAndValidateBlocks(ClanWebsite website, List<PostBlockInput> blocks) {
        if (blocks == null) {
            return null;
        }
        for (PostBlockInput block : blocks) {
            if (block.type() != PostBlockType.TEXT) {
                MediaAsset asset = requireOwnedAsset(website, block.assetId());
                if (!matchesBlockType(block.type(), asset.getMediaType())) {
                    throw WebsiteException.invalid();
                }
            }
        }
        try {
            return JSON.writeValueAsString(blocks);
        } catch (JsonProcessingException ex) {
            throw WebsiteException.state();
        }
    }

    public List<PostBlockInput> parseStoredBlocks(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return JSON.readValue(raw, BLOCK_LIST);
        } catch (JsonProcessingException ex) {
            throw WebsiteException.state();
        }
    }

    public void verifyAssetsForPublish(Post post) {
        if (post.getCoverAsset() != null) {
            resolveCover(post.getWebsite(), post.getCoverAsset().getId());
        }
        List<PostBlockInput> blocks = parseStoredBlocks(post.getContentBlocksJson());
        if (blocks != null) {
            serializeAndValidateBlocks(post.getWebsite(), blocks);
        }
    }

    public void syncPostAssets(Post post, MediaAsset coverAsset, List<PostBlockInput> blocks) {
        Set<Long> assetIds = new LinkedHashSet<>();
        if (coverAsset != null) {
            assetIds.add(coverAsset.getId());
        }
        if (blocks != null) {
            for (PostBlockInput block : blocks) {
                if (block.assetId() != null) {
                    assetIds.add(block.assetId());
                }
            }
        }
        postAssets.deleteByPostId(post.getId());
        postAssets.flush();
        if (assetIds.isEmpty()) {
            return;
        }
        Map<Long, MediaAsset> found = new LinkedHashMap<>();
        assets.findAllById(assetIds).forEach(a -> found.put(a.getId(), a));
        List<WebsitePostAsset> links = new ArrayList<>(assetIds.size());
        for (Long assetId : assetIds) {
            MediaAsset asset = found.get(assetId);
            if (asset == null) {
                throw WebsiteException.invalid();
            }
            links.add(WebsitePostAsset.builder().post(post).asset(asset).build());
        }
        postAssets.saveAllAndFlush(links);
    }

    public PostManagementResponse toManagementResponse(Post post) {
        PostManagementResponse base = mapper.management(post);
        boolean owner = mediaReadAccess.owner(post.getWebsite().getClan().getId());
        List<PostBlockResponse> blocks = hydrateBlocks(post.getWebsite().getId(), post.getContentBlocksJson(), owner);
        if (base.coverAssetId() == null && blocks == null) {
            return base;
        }
        return new PostManagementResponse(
                base.id(),
                base.websiteId(),
                base.authorId(),
                base.slug(),
                base.title(),
                base.content(),
                base.excerpt(),
                base.status(),
                base.version(),
                base.publishedAt(),
                base.coverAssetId() != null && assets.isReadable(base.coverAssetId(), owner) ? base.coverAssetId() : null,
                blocks);
    }

    public PostContentResponse toContentResponse(Post post) {
        PostContentResponse base = mapper.content(post);
        List<PostBlockResponse> blocks = hydrateBlocks(post.getWebsite().getId(), post.getContentBlocksJson(), false);
        if (base.coverAssetId() == null && blocks == null) {
            return base;
        }
        return new PostContentResponse(
                base.slug(),
                base.title(),
                base.content(),
                base.excerpt(),
                base.publishedAt(),
                base.coverAssetId() != null && assets.isReadable(base.coverAssetId(), false) ? base.coverAssetId() : null,
                blocks);
    }

    public DownloadTarget resolveDownloadTarget(ClanWebsite website, Long assetId) {
        if (assetId == null || assetId <= 0) {
            throw WebsiteAuthorization.notFound();
        }
        if (!assets.isReadable(assetId, false)) {
            throw WebsiteAuthorization.notFound();
        }
        var upload = uploads.findByAssetIdAndWebsiteIdAndStatus(
                assetId, website.getId(), WebsiteMediaUploadStatus.VERIFIED);
        if (upload.isPresent()) {
            WebsiteMediaUpload row = upload.get();
            return new WebsiteSealedTarget(row.getSealedKey(), row.getContentType());
        }
        MediaAsset asset = assets.findById(assetId).orElseThrow(WebsiteAuthorization::notFound);
        if (asset.getAlbum() == null
                || asset.getAlbum().getClan() == null
                || !Objects.equals(asset.getAlbum().getClan().getId(), website.getClan().getId())
                || asset.getFileUrl() == null
                || asset.getFileUrl().isBlank()) {
            throw WebsiteAuthorization.notFound();
        }
        return new ClanAlbumAssetTarget(
                asset.getFileUrl(),
                asset.getUploader() == null ? null : asset.getUploader().getId());
    }

    public PrivateMediaFileResponse signDownload(DownloadTarget target, boolean inline) {
        if (target instanceof WebsiteSealedTarget sealed) {
            return storage.websiteMediaDownload(sealed.sealedKey(), sealed.contentType(), inline);
        }
        if (target instanceof ClanAlbumAssetTarget albumAsset) {
            PrivateMediaFileResponse signed = storage.mediaAssetDownload(
                    albumAsset.fileUrl(), albumAsset.uploaderId());
            if (signed == null) {
                throw WebsiteAuthorization.notFound();
            }
            return signed;
        }
        throw WebsiteAuthorization.notFound();
    }

    public boolean postContainsAsset(Post post, Long assetId) {
        if (assetId == null || assetId <= 0) {
            return false;
        }
        if (post.getCoverAsset() != null && Objects.equals(post.getCoverAsset().getId(), assetId)) {
            return true;
        }
        List<PostBlockInput> blocks = parseStoredBlocks(post.getContentBlocksJson());
        if (blocks != null) {
            for (PostBlockInput block : blocks) {
                if (Objects.equals(block.assetId(), assetId)) {
                    return true;
                }
            }
        }
        return postAssets.existsByPostIdAndAssetId(post.getId(), assetId);
    }

    private List<PostBlockResponse> hydrateBlocks(Long websiteId, String blocksJson, boolean owner) {
        List<PostBlockInput> blocks = parseStoredBlocks(blocksJson);
        if (blocks == null) {
            return null;
        }
        Set<Long> assetIds = new LinkedHashSet<>();
        for (PostBlockInput block : blocks) {
            if (block.assetId() != null) {
                assetIds.add(block.assetId());
            }
        }
        Map<Long, MediaAsset> assetMap = new LinkedHashMap<>();
        Map<Long, WebsiteMediaUpload> uploadMap = new LinkedHashMap<>();
        if (!assetIds.isEmpty()) {
            assets.findAllById(assetIds).forEach(a -> assetMap.put(a.getId(), a));
            uploads.findByAssetIdInAndWebsiteIdAndStatus(
                    assetIds, websiteId, WebsiteMediaUploadStatus.VERIFIED)
                    .forEach(u -> uploadMap.put(u.getAsset().getId(), u));
        }
        List<PostBlockResponse> result = new ArrayList<>(blocks.size());
        for (PostBlockInput block : blocks) {
            if (block.type() == PostBlockType.TEXT) {
                result.add(new PostBlockResponse(PostBlockType.TEXT, block.text(), null, null, null, null, null));
                continue;
            }
            MediaAsset asset = assetMap.get(block.assetId());
            if (asset == null || !assets.isReadable(asset.getId(), owner)) {
                continue;
            }
            WebsiteMediaUpload upload = uploadMap.get(block.assetId());
            String mimeType = upload != null ? upload.getContentType() : asset.getMimeType();
            Long fileSize = upload != null ? Long.valueOf(upload.getFileSize()) : asset.getFileSize();
            String fileName = upload != null ? upload.getFileName() : null;
            result.add(new PostBlockResponse(
                    block.type(),
                    null,
                    block.assetId(),
                    block.caption(),
                    mimeType,
                    fileSize,
                    fileName));
        }
        return List.copyOf(result);
    }

    private MediaAsset requireOwnedAsset(ClanWebsite website, Long assetId) {
        if (assetId == null || assetId <= 0) {
            throw WebsiteException.invalid();
        }
        MediaAsset asset = assets.findById(assetId).orElseThrow(WebsiteException::invalid);
        mediaReadAccess.requireAsset(asset, website.getClan().getId());
        try {
            long size = asset.getFileSize() == null ? 0L : asset.getFileSize();
            WebsiteMediaPolicy.validate(asset.getMimeType(), size);
        } catch (RuntimeException ex) {
            throw WebsiteException.invalid();
        }
        var upload = uploads.findByAssetIdAndWebsiteIdAndStatus(
                assetId, website.getId(), WebsiteMediaUploadStatus.VERIFIED);
        if (upload.isPresent()) {
            return asset;
        }
        if (asset.getAlbum() != null
                && asset.getAlbum().getClan() != null
                && Objects.equals(asset.getAlbum().getClan().getId(), website.getClan().getId())
                && asset.getFileUrl() != null
                && !asset.getFileUrl().isBlank()) {
            return asset;
        }
        throw WebsiteException.invalid();
    }

    private boolean matchesBlockType(PostBlockType blockType, MediaType mediaType) {
        return switch (blockType) {
            case IMAGE -> mediaType == MediaType.IMAGE;
            case VIDEO -> mediaType == MediaType.VIDEO;
            case FILE -> mediaType == MediaType.DOCUMENT;
            case TEXT -> false;
        };
    }
}
