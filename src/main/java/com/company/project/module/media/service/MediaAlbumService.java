package com.company.project.module.media.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.media.dto.request.CreateMediaAlbumRequest;
import com.company.project.module.media.dto.request.UpdateMediaAlbumRequest;
import com.company.project.module.media.dto.response.MediaAlbumDetailResponse;
import com.company.project.module.media.dto.response.MediaAlbumResponse;
import org.springframework.data.domain.Pageable;

public interface MediaAlbumService {

    MediaAlbumResponse createAlbum(Long clanId, CreateMediaAlbumRequest request);

    MediaAlbumDetailResponse getAlbum(Long clanId, Long albumId, Pageable assetPageable);

    PageResponse<MediaAlbumResponse> getAlbums(Long clanId, String keyword, Long branchId, boolean unassigned, Pageable pageable);

    MediaAlbumResponse updateAlbum(Long clanId, Long albumId, UpdateMediaAlbumRequest request);

    MediaAlbumResponse assignBranch(Long clanId, Long albumId, Long branchId);

    void deleteAlbum(Long clanId, Long albumId, boolean cascadeAssets);
}
