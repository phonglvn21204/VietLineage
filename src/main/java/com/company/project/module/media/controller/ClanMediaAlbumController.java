package com.company.project.module.media.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.media.dto.request.AlbumBranchRequest;
import com.company.project.module.media.validator.MediaPageValidator;
import com.company.project.common.response.PageResponse;
import com.company.project.module.media.dto.request.CreateMediaAlbumRequest;
import com.company.project.module.media.dto.request.UpdateMediaAlbumRequest;
import com.company.project.module.media.dto.response.MediaAlbumDetailResponse;
import com.company.project.module.media.dto.response.MediaAlbumResponse;
import com.company.project.module.media.service.MediaAlbumService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clans/{clanId}/media-albums")
@RequiredArgsConstructor
@Slf4j
public class ClanMediaAlbumController {

    private final MediaAlbumService mediaAlbumService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MediaAlbumResponse> create(
            @PathVariable Long clanId,
            @Valid @RequestBody CreateMediaAlbumRequest request) {
        return ApiResponse.created(mediaAlbumService.createAlbum(clanId, request));
    }

    @GetMapping
    public ApiResponse<PageResponse<MediaAlbumResponse>> list(
            @PathVariable Long clanId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long branchId,
            @RequestParam(defaultValue = "false") boolean unassigned,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = MediaPageValidator.page(page, size);
        return ApiResponse.success(mediaAlbumService.getAlbums(clanId, keyword, branchId, unassigned, pageable));
    }

    @GetMapping("/{albumId}")
    public ApiResponse<MediaAlbumDetailResponse> get(
            @PathVariable Long clanId,
            @PathVariable Long albumId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable assetPageable = MediaPageValidator.page(page, size);
        return ApiResponse.success(mediaAlbumService.getAlbum(clanId, albumId, assetPageable));
    }

    @PutMapping("/{albumId}")
    public ApiResponse<MediaAlbumResponse> update(
            @PathVariable Long clanId,
            @PathVariable Long albumId,
            @Valid @RequestBody UpdateMediaAlbumRequest request) {
        return ApiResponse.success(mediaAlbumService.updateAlbum(clanId, albumId, request));
    }

    @PutMapping("/{albumId}/branch")
    public ApiResponse<MediaAlbumResponse> assignBranch(@PathVariable Long clanId,
            @PathVariable Long albumId, @Valid @RequestBody AlbumBranchRequest request) {
        return ApiResponse.success(mediaAlbumService.assignBranch(clanId, albumId, request.branchId()));
    }

    @DeleteMapping("/{albumId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable Long clanId,
            @PathVariable Long albumId,
            @RequestParam(defaultValue = "false") boolean cascade) {
        mediaAlbumService.deleteAlbum(clanId, albumId, cascade);
    }
}
