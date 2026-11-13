package com.company.project.module.media.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.media.dto.request.CreateMediaAssetRequest;
import com.company.project.module.media.dto.request.UpdateMediaAssetRequest;
import com.company.project.module.media.dto.response.MediaAssetResponse;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import org.springframework.data.domain.Pageable;

public interface MediaAssetService {

    MediaAssetResponse createAsset(Long clanId, CreateMediaAssetRequest request);

    MediaAssetResponse getAsset(Long clanId, Long assetId);

    PrivateMediaFileResponse getAssetDownload(Long clanId, Long assetId);

    PageResponse<MediaAssetResponse> getAssets(Long clanId, Long albumId, MediaType mediaType, Pageable pageable);

    MediaAssetResponse updateAsset(Long clanId, Long assetId, UpdateMediaAssetRequest request);

    void deleteAsset(Long clanId, Long assetId);

    void assignAssetToMember(Long clanId, Long memberId, Long assetId);

    void removeAssetFromMember(Long clanId, Long memberId, Long assetId);

    PageResponse<MediaAssetResponse> getMemberAssets(Long clanId, Long memberId, Pageable pageable);
}
