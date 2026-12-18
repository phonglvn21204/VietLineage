package com.company.project.module.media.service.impl;

import com.company.project.common.exception.DatabaseConstraints;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.media.dto.request.CreateMediaAssetRequest;
import com.company.project.module.media.dto.request.UpdateMediaAssetRequest;
import com.company.project.module.media.dto.response.MediaAssetResponse;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.exception.MediaAlbumNotFoundException;
import com.company.project.module.media.exception.MediaAssetInUseException;
import com.company.project.module.media.exception.MediaAssetNotFoundException;
import com.company.project.module.media.exception.MediaException;
import com.company.project.module.media.mapper.MediaAssetMapper;
import com.company.project.module.media.repository.MediaAlbumRepository;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.media.service.MediaAssetService;
import com.company.project.module.media.support.MediaAuthorization;
import com.company.project.module.media.support.MediaReadAccess;
import com.company.project.module.media.validator.MediaInputValidator;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.user.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class MediaAssetServiceImpl implements MediaAssetService {

    private final MediaAssetRepository mediaAssetRepository;
    private final MediaAlbumRepository mediaAlbumRepository;
    private final FamilyMemberRepository familyMemberRepository;
    private final MediaAssetMapper mediaAssetMapper;
    private final MediaAuthorization mediaAuthorization;
    private final MediaReadAccess readAccess;
    private final MediaInputValidator mediaInputValidator;
    private final StorageService storageService;

    @Override
    @Transactional
    public MediaAssetResponse createAsset(Long clanId, CreateMediaAssetRequest request) {
        log.info("Creating media asset in clanId={}", clanId);
        mediaAuthorization.lockForMember(clanId);
        mediaInputValidator.validateAssetUpload(request);

        MediaAlbum album = null;
        if (request.getAlbumId() != null) {
            album = mediaAlbumRepository.findByIdAndClanId(request.getAlbumId(), clanId)
                    .orElseThrow(() -> new MediaAlbumNotFoundException(request.getAlbumId()));
        }

        User uploader = mediaAuthorization.caller();

        MediaAsset asset = mediaAssetMapper.toEntity(request);
        asset.setAlbum(album);
        asset.setUploader(uploader);

        MediaAsset saved = mediaAssetRepository.save(asset);
        return toResponse(saved);
    }

    @Override
    public MediaAssetResponse getAsset(Long clanId, Long assetId) {
        mediaAuthorization.requireMember(clanId);

        MediaAsset asset = mediaAssetRepository.findByIdAndAlbumClanId(assetId, clanId)
                .orElseThrow(() -> new MediaAssetNotFoundException(assetId));
        readAccess.requireAsset(asset, clanId);
        return toResponse(asset);
    }

    @Override
    public PrivateMediaFileResponse getAssetDownload(Long clanId, Long assetId) {
        mediaAuthorization.requireMember(clanId);
        MediaAsset asset = mediaAssetRepository.findByIdAndAlbumClanId(assetId, clanId)
                .orElseThrow(() -> new MediaAssetNotFoundException(assetId));
        readAccess.requireAsset(asset, clanId);
        PrivateMediaFileResponse signed = storageService.mediaAssetDownload(asset.getFileUrl(),
                asset.getUploader() == null ? null : asset.getUploader().getId());
        if (signed == null) throw MediaException.invalidRequest("Media asset is not in private storage");
        return signed;
    }

    @Override
    public PageResponse<MediaAssetResponse> getAssets(Long clanId, Long albumId, MediaType mediaType, Pageable pageable) {
        mediaAuthorization.requireMember(clanId);

        if (albumId != null) {
            mediaAlbumRepository.findByIdAndClanId(albumId, clanId)
                    .orElseThrow(() -> new MediaAlbumNotFoundException(albumId));
        }
        Page<MediaAsset> page = mediaAssetRepository.findReadable(clanId, albumId, mediaType, null,
                readAccess.owner(clanId), pageable);

        return PageResponse.from(page.map(this::toResponse));
    }

    @Override
    @Transactional
    public MediaAssetResponse updateAsset(Long clanId, Long assetId, UpdateMediaAssetRequest request) {
        log.info("Updating media asset id={} in clanId={}", assetId, clanId);
        mediaAuthorization.lockForMember(clanId);

        MediaAsset asset = mediaAssetRepository.findById(assetId)
                .orElseThrow(() -> new MediaAssetNotFoundException(assetId));

        validateAssetBelongsToClan(asset, clanId);
        readAccess.requireAsset(asset, clanId);
        mediaAuthorization.requireAssetManage(asset, clanId);

        if (request.getAlbumId() != null) {
            MediaAlbum newAlbum = mediaAlbumRepository.findByIdAndClanId(request.getAlbumId(), clanId)
                    .orElseThrow(() -> new MediaAlbumNotFoundException(request.getAlbumId()));
            asset.setAlbum(newAlbum);
        }

        if (request.getCaption() != null) {
            asset.setCaption(request.getCaption());
        }

        if (request.getThumbnailUrl() != null) {
            if (!request.getThumbnailUrl().isBlank() && !MediaInputValidator.isValidUrl(request.getThumbnailUrl())) {
                throw MediaException.invalidRequest("Thumbnail URL must be a valid HTTP or HTTPS URL");
            }
            asset.setThumbnailUrl(request.getThumbnailUrl());
        }

        MediaAsset updated = mediaAssetRepository.save(asset);
        return toResponse(updated);
    }

    @Override
    @Transactional
    public void deleteAsset(Long clanId, Long assetId) {
        log.info("Deleting media asset id={} in clanId={}", assetId, clanId);
        mediaAuthorization.lockForMember(clanId);

        MediaAsset asset = mediaAssetRepository.findById(assetId)
                .orElseThrow(() -> new MediaAssetNotFoundException(assetId));

        validateAssetBelongsToClan(asset, clanId);
        readAccess.requireAsset(asset, clanId);
        mediaAuthorization.requireAssetManage(asset, clanId);

        // Removing an album copy must not destroy the requester's private AI result.
        if (asset.getRestorationResult() != null) {
            if (!asset.getFamilyMembers().isEmpty() || !asset.getEvents().isEmpty()
                    || mediaAssetRepository.isUsedByWebsite(assetId)) {
                throw new MediaAssetInUseException(assetId);
            }
            asset.setAlbum(null);
            asset.setFileUrl(null);
            mediaAssetRepository.flush();
            return;
        }

        try {
            mediaAssetRepository.delete(asset);
            mediaAssetRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraints.isForeignKeyViolation(ex)) {
                throw new MediaAssetInUseException(assetId);
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public void assignAssetToMember(Long clanId, Long memberId, Long assetId) {
        log.info("Assigning media asset id={} to memberId={} in clanId={}", assetId, memberId, clanId);
        mediaAuthorization.lockForAlbumManage(clanId);

        FamilyMember member = familyMemberRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", memberId));
        validateMemberBelongsToClan(member, clanId);
        readAccess.requireMember(member);

        MediaAsset asset = mediaAssetRepository.findById(assetId)
                .orElseThrow(() -> new MediaAssetNotFoundException(assetId));
        validateAssetBelongsToClan(asset, clanId);
        readAccess.requireAsset(asset, clanId);

        if (!member.getMediaAssets().contains(asset)) {
            member.getMediaAssets().add(asset);
            familyMemberRepository.save(member);
        }
    }

    @Override
    @Transactional
    public void removeAssetFromMember(Long clanId, Long memberId, Long assetId) {
        log.info("Removing media asset id={} from memberId={} in clanId={}", assetId, memberId, clanId);
        mediaAuthorization.lockForAlbumManage(clanId);

        FamilyMember member = familyMemberRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", memberId));
        validateMemberBelongsToClan(member, clanId);
        readAccess.requireMember(member);

        MediaAsset asset = mediaAssetRepository.findById(assetId)
                .orElseThrow(() -> new MediaAssetNotFoundException(assetId));

        validateAssetBelongsToClan(asset, clanId);
        readAccess.requireAsset(asset, clanId);
        member.getMediaAssets().remove(asset);
        familyMemberRepository.save(member);
    }

    @Override
    public PageResponse<MediaAssetResponse> getMemberAssets(Long clanId, Long memberId, Pageable pageable) {
        mediaAuthorization.requireMember(clanId);

        FamilyMember member = familyMemberRepository.findById(memberId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", memberId));
        validateMemberBelongsToClan(member, clanId);
        readAccess.requireMember(member);

        Page<MediaAsset> page = mediaAssetRepository.findReadable(clanId, null, null, memberId,
                readAccess.owner(clanId), pageable);
        return PageResponse.from(page.map(this::toResponse));
    }

    private MediaAssetResponse toResponse(MediaAsset asset) {
        MediaAssetResponse response = mediaAssetMapper.toResponse(asset);
        PrivateMediaFileResponse signed = storageService.mediaAssetDownload(asset.getFileUrl(),
                asset.getUploader() == null ? null : asset.getUploader().getId());
        if (signed != null) response.setViewUrl(signed.url());
        return response;
    }

    private void validateAssetBelongsToClan(MediaAsset asset, Long clanId) {
        if (asset.getAlbum() != null) {
            if (!clanId.equals(asset.getAlbum().getClan().getId())) {
                throw new MediaAssetNotFoundException(asset.getId());
            }
        } else if (asset.getUploader() == null || !mediaAuthorization.callerId().equals(asset.getUploader().getId())) {
            throw new MediaAssetNotFoundException(asset.getId());
        }
    }

    private void validateMemberBelongsToClan(FamilyMember member, Long clanId) {
        if (member.getFamilyTree() == null || member.getFamilyTree().getClan() == null
                || !clanId.equals(member.getFamilyTree().getClan().getId())) {
            throw new ResourceNotFoundException("FamilyMember", member.getId());
        }
    }
}
