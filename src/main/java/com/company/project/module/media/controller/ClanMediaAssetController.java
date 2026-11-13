package com.company.project.module.media.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.media.dto.request.CreateMediaAssetRequest;
import com.company.project.module.media.dto.request.UpdateMediaAssetRequest;
import com.company.project.module.media.dto.response.MediaAssetResponse;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.service.MediaAssetService;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clans/{clanId}")
@RequiredArgsConstructor
@Slf4j
public class ClanMediaAssetController {

    private final MediaAssetService mediaAssetService;

    @PostMapping("/media-assets")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MediaAssetResponse> create(
            @PathVariable Long clanId,
            @Valid @RequestBody CreateMediaAssetRequest request) {
        return ApiResponse.created(mediaAssetService.createAsset(clanId, request));
    }

    @GetMapping("/media-assets")
    public ApiResponse<PageResponse<MediaAssetResponse>> list(
            @PathVariable Long clanId,
            @RequestParam(required = false) Long albumId,
            @RequestParam(required = false) MediaType mediaType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").descending());
        return ApiResponse.success(mediaAssetService.getAssets(clanId, albumId, mediaType, pageable));
    }

    @GetMapping("/media-assets/{assetId}")
    public ApiResponse<MediaAssetResponse> get(
            @PathVariable Long clanId,
            @PathVariable Long assetId) {
        return ApiResponse.success(mediaAssetService.getAsset(clanId, assetId));
    }

    @GetMapping("/media-assets/{assetId}/download-url")
    public ApiResponse<PrivateMediaFileResponse> downloadUrl(
            @PathVariable Long clanId,
            @PathVariable Long assetId) {
        return ApiResponse.success(mediaAssetService.getAssetDownload(clanId, assetId));
    }

    @PatchMapping("/media-assets/{assetId}")
    public ApiResponse<MediaAssetResponse> update(
            @PathVariable Long clanId,
            @PathVariable Long assetId,
            @Valid @RequestBody UpdateMediaAssetRequest request) {
        return ApiResponse.success(mediaAssetService.updateAsset(clanId, assetId, request));
    }

    @DeleteMapping("/media-assets/{assetId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable Long clanId,
            @PathVariable Long assetId) {
        mediaAssetService.deleteAsset(clanId, assetId);
    }

    @PostMapping("/media-assets/{assetId}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assignToMember(
            @PathVariable Long clanId,
            @PathVariable Long assetId,
            @PathVariable Long memberId) {
        mediaAssetService.assignAssetToMember(clanId, memberId, assetId);
    }

    @DeleteMapping("/media-assets/{assetId}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeFromMember(
            @PathVariable Long clanId,
            @PathVariable Long assetId,
            @PathVariable Long memberId) {
        mediaAssetService.removeAssetFromMember(clanId, memberId, assetId);
    }

    @GetMapping("/members/{memberId}/media")
    public ApiResponse<PageResponse<MediaAssetResponse>> listMemberAssets(
            @PathVariable Long clanId,
            @PathVariable Long memberId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").descending());
        return ApiResponse.success(mediaAssetService.getMemberAssets(clanId, memberId, pageable));
    }
}
