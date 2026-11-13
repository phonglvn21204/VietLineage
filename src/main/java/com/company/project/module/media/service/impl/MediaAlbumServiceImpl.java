package com.company.project.module.media.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.media.dto.request.CreateMediaAlbumRequest;
import com.company.project.module.media.dto.request.UpdateMediaAlbumRequest;
import com.company.project.module.media.dto.response.MediaAlbumDetailResponse;
import com.company.project.module.media.dto.response.MediaAlbumResponse;
import com.company.project.module.media.dto.response.MediaAssetResponse;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.exception.MediaAlbumNotFoundException;
import com.company.project.module.media.exception.MediaException;
import com.company.project.module.media.mapper.MediaAlbumMapper;
import com.company.project.module.media.mapper.MediaAssetMapper;
import com.company.project.module.media.repository.MediaAlbumRepository;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.media.service.MediaAlbumService;
import com.company.project.module.media.service.MediaAssetService;
import com.company.project.module.media.support.MediaAuthorization;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class MediaAlbumServiceImpl implements MediaAlbumService {

    private final MediaAlbumRepository mediaAlbumRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final MediaAlbumMapper mediaAlbumMapper;
    private final MediaAssetMapper mediaAssetMapper;
    private final MediaAuthorization mediaAuthorization;
    private final StorageService storageService;
    @Lazy
    private final MediaAssetService mediaAssetService;

    @Override
    @Transactional
    public MediaAlbumResponse createAlbum(Long clanId, CreateMediaAlbumRequest request) {
        log.info("Creating media album for clanId={}", clanId);
        Clan clan = mediaAuthorization.requireAlbumManage(clanId);

        String trimmedName = request.getName().trim();
        if (mediaAlbumRepository.existsByClanIdAndName(clanId, trimmedName)) {
            throw MediaException.duplicateAlbumName(trimmedName);
        }

        MediaAlbum album = mediaAlbumMapper.toEntity(request);
        album.setClan(clan);
        album.setName(trimmedName);

        MediaAlbum saved = mediaAlbumRepository.save(album);
        return toResponse(saved, 0L);
    }

    @Override
    public MediaAlbumDetailResponse getAlbum(Long clanId, Long albumId, Pageable assetPageable) {
        mediaAuthorization.requireMember(clanId);

        MediaAlbum album = mediaAlbumRepository.findByIdAndClanId(albumId, clanId)
                .orElseThrow(() -> new MediaAlbumNotFoundException(albumId));

        long assetCount = mediaAlbumRepository.countAssetsByAlbumId(albumId);
        Page<MediaAsset> assetPage = mediaAssetRepository.findByAlbumId(albumId, assetPageable);
        PageResponse<MediaAssetResponse> assets = PageResponse.from(assetPage.map(this::assetResponse));

        return MediaAlbumDetailResponse.builder()
                .id(album.getId())
                .clanId(clanId)
                .name(album.getName())
                .description(album.getDescription())
                .coverUrl(album.getCoverUrl())
                .coverViewUrl(coverViewUrl(album))
                .assetCount(assetCount)
                .assets(assets)
                .createdAt(album.getCreatedAt())
                .updatedAt(album.getUpdatedAt())
                .build();
    }

    @Override
    public PageResponse<MediaAlbumResponse> getAlbums(Long clanId, String keyword, Pageable pageable) {
        mediaAuthorization.requireMember(clanId);

        Page<MediaAlbum> page;
        if (keyword != null && !keyword.isBlank()) {
            page = mediaAlbumRepository.findByClanIdAndNameContainingIgnoreCase(clanId, keyword.trim(), pageable);
        } else {
            page = mediaAlbumRepository.findByClanId(clanId, pageable);
        }

        Page<MediaAlbumResponse> responsePage = page.map(album -> {
            long assetCount = mediaAlbumRepository.countAssetsByAlbumId(album.getId());
            return toResponse(album, assetCount);
        });

        return PageResponse.from(responsePage);
    }

    @Override
    @Transactional
    public MediaAlbumResponse updateAlbum(Long clanId, Long albumId, UpdateMediaAlbumRequest request) {
        log.info("Updating media album id={} for clanId={}", albumId, clanId);
        mediaAuthorization.requireAlbumManage(clanId);

        MediaAlbum album = mediaAlbumRepository.findByIdAndClanId(albumId, clanId)
                .orElseThrow(() -> new MediaAlbumNotFoundException(albumId));

        String trimmedName = request.getName().trim();
        if (mediaAlbumRepository.existsByClanIdAndNameAndIdNot(clanId, trimmedName, albumId)) {
            throw MediaException.duplicateAlbumName(trimmedName);
        }

        album.setName(trimmedName);
        album.setDescription(request.getDescription());
        album.setCoverUrl(request.getCoverUrl());

        MediaAlbum updated = mediaAlbumRepository.save(album);
        long assetCount = mediaAlbumRepository.countAssetsByAlbumId(albumId);
        return toResponse(updated, assetCount);
    }

    private MediaAlbumResponse toResponse(MediaAlbum album, long count) {
        MediaAlbumResponse response = mediaAlbumMapper.toResponse(album, count);
        response.setCoverViewUrl(coverViewUrl(album));
        return response;
    }

    private String coverViewUrl(MediaAlbum album) {
        if (album.getCoverUrl() == null) return null;
        return mediaAssetRepository.findFirstByAlbumIdAndFileUrl(album.getId(), album.getCoverUrl())
                .map(this::signedUrl).orElse(null);
    }

    private MediaAssetResponse assetResponse(MediaAsset asset) {
        MediaAssetResponse response = mediaAssetMapper.toResponse(asset);
        response.setViewUrl(signedUrl(asset));
        return response;
    }

    private String signedUrl(MediaAsset asset) {
        PrivateMediaFileResponse signed = storageService.mediaAssetDownload(asset.getFileUrl(),
                asset.getUploader() == null ? null : asset.getUploader().getId());
        return signed == null ? null : signed.url();
    }

    @Override
    @Transactional
    public void deleteAlbum(Long clanId, Long albumId, boolean cascadeAssets) {
        log.info("Deleting media album id={} for clanId={}, cascadeAssets={}", albumId, clanId, cascadeAssets);
        mediaAuthorization.requireAlbumManage(clanId);

        MediaAlbum album = mediaAlbumRepository.findByIdAndClanId(albumId, clanId)
                .orElseThrow(() -> new MediaAlbumNotFoundException(albumId));

        long assetCount = mediaAlbumRepository.countAssetsByAlbumId(albumId);
        if (assetCount > 0) {
            if (cascadeAssets) {
                // Delete all assets in album (each asset is deleted via mediaAssetService to verify FK constraints)
                List<MediaAsset> assetsToDelete = new ArrayList<>(album.getAssets());
                for (MediaAsset asset : assetsToDelete) {
                    mediaAssetService.deleteAsset(clanId, asset.getId());
                }
            } else {
                throw MediaException.albumNotEmpty();
            }
        }

        mediaAlbumRepository.delete(album);
    }
}
