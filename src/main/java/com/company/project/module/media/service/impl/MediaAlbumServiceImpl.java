package com.company.project.module.media.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.media.support.MediaReadAccess;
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
import org.springframework.transaction.annotation.Isolation;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class MediaAlbumServiceImpl implements MediaAlbumService {

    private final MediaAlbumRepository mediaAlbumRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final MediaAlbumMapper mediaAlbumMapper;
    private final MediaAssetMapper mediaAssetMapper;
    private final MediaAuthorization mediaAuthorization;
    private final MediaReadAccess readAccess;
    private final FamilyBranchRepository branches;
    private final StorageService storageService;
    @Lazy
    private final MediaAssetService mediaAssetService;

    @Override
    @Transactional
    public MediaAlbumResponse createAlbum(Long clanId, CreateMediaAlbumRequest request) {
        log.info("Creating media album for clanId={}", clanId);
        Clan clan = mediaAuthorization.lockForAlbumManage(clanId);

        String trimmedName = request.getName().trim();
        if (mediaAlbumRepository.existsByClanIdAndName(clanId, trimmedName)) {
            throw MediaException.duplicateAlbumName(trimmedName);
        }

        MediaAlbum album = mediaAlbumMapper.toEntity(request);
        album.setClan(clan);
        album.setBranch(resolveBranch(clanId, request.getBranchId(), true));
        album.setName(trimmedName);

        MediaAlbum saved = mediaAlbumRepository.save(album);
        return toResponse(saved, 0L);
    }

    @Override
    public MediaAlbumDetailResponse getAlbum(Long clanId, Long albumId, Pageable assetPageable) {
        mediaAuthorization.requireMember(clanId);

        MediaAlbum album = mediaAlbumRepository.findByIdAndClanId(albumId, clanId)
                .orElseThrow(() -> new MediaAlbumNotFoundException(albumId));

        long assetCount = mediaAssetRepository.countReadable(albumId, readAccess.owner(clanId));
        Page<MediaAsset> assetPage = mediaAssetRepository.findReadable(clanId, albumId, null, null, readAccess.owner(clanId), assetPageable);
        PageResponse<MediaAssetResponse> assets = PageResponse.from(assetPage.map(this::assetResponse));

        return MediaAlbumDetailResponse.builder()
                .id(album.getId())
                .clanId(clanId)
                .branchId(album.getBranch() == null ? null : album.getBranch().getId())
                .treeId(album.getBranch() == null ? null : album.getBranch().getTree().getId())
                .name(album.getName())
                .description(album.getDescription())
                .coverUrl(readableCover(album))
                .coverViewUrl(coverViewUrl(album))
                .assetCount(assetCount)
                .assets(assets)
                .createdAt(album.getCreatedAt())
                .updatedAt(album.getUpdatedAt())
                .build();
    }

    @Override
    public PageResponse<MediaAlbumResponse> getAlbums(Long clanId, String keyword, Long branchId, boolean unassigned, Pageable pageable) {
        mediaAuthorization.requireMember(clanId);

        if (branchId != null && (branchId <= 0 || unassigned)) {
            throw MediaException.invalidRequest("Use a positive branchId or unassigned, not both");
        }
        if (branchId != null) {
            resolveBranch(clanId, branchId, false);
        }
        if (keyword != null && keyword.length() > 255) {
            throw MediaException.invalidRequest("Keyword must not exceed 255 characters");
        }
        Page<MediaAlbum> page = mediaAlbumRepository.findFiltered(clanId,
                keyword == null ? "" : keyword.trim(), branchId, unassigned, pageable);

        Page<MediaAlbumResponse> responsePage = page.map(album -> {
            long assetCount = mediaAssetRepository.countReadable(album.getId(), readAccess.owner(clanId));
            return toResponse(album, assetCount);
        });

        return PageResponse.from(responsePage);
    }

    @Override
    @Transactional
    public MediaAlbumResponse updateAlbum(Long clanId, Long albumId, UpdateMediaAlbumRequest request) {
        log.info("Updating media album id={} for clanId={}", albumId, clanId);
        mediaAuthorization.lockForAlbumManage(clanId);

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
        long assetCount = mediaAssetRepository.countReadable(albumId, readAccess.owner(clanId));
        return toResponse(updated, assetCount);
    }

    private MediaAlbumResponse toResponse(MediaAlbum album, long count) {
        MediaAlbumResponse response = mediaAlbumMapper.toResponse(album, count);
        response.setCoverUrl(readableCover(album));
        response.setCoverViewUrl(coverViewUrl(album));
        return response;
    }

    private String readableCover(MediaAlbum album) {
        if (album.getCoverUrl() == null) {
            return null;
        }
        return mediaAssetRepository.findFirstByAlbumIdAndFileUrl(album.getId(), album.getCoverUrl())
                .filter(asset -> mediaAssetRepository.isReadable(asset.getId(), readAccess.owner(album.getClan().getId())))
                .map(MediaAsset::getFileUrl).orElse(null);
    }

    @Override
    @Transactional
    public MediaAlbumResponse assignBranch(Long clanId, Long albumId, Long branchId) {
        mediaAuthorization.lockForAlbumManage(clanId);
        MediaAlbum album = mediaAlbumRepository.findByIdAndClanId(albumId, clanId)
                .orElseThrow(() -> new MediaAlbumNotFoundException(albumId));
        album.setBranch(resolveBranch(clanId, branchId, true));
        mediaAlbumRepository.flush();
        return toResponse(album, mediaAssetRepository.countReadable(albumId, readAccess.owner(clanId)));
    }

    private FamilyBranch resolveBranch(Long clanId, Long branchId, boolean writing) {
        if (branchId == null) {
            return null;
        }
        FamilyBranch branch = branches.findById(branchId)
                .filter(b -> clanId.equals(b.getTree().getClan().getId()))
                .orElseThrow(() -> new ResourceNotFoundException("FamilyBranch", branchId));
        if (writing && branch.getStatus() != BranchStatus.ACTIVE) {
            throw MediaException.invalidRequest("Cannot assign an archived branch");
        }
        if (writing && branch.getRootMember() != null) {
            readAccess.requireMember(branch.getRootMember());
        }
        return branch;
    }

    private String coverViewUrl(MediaAlbum album) {
        if (album.getCoverUrl() == null) return null;
        return mediaAssetRepository.findFirstByAlbumIdAndFileUrl(album.getId(), album.getCoverUrl())
                .filter(asset -> mediaAssetRepository.isReadable(asset.getId(), readAccess.owner(album.getClan().getId())))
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
        mediaAuthorization.lockForAlbumManage(clanId);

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
