package com.company.project.module.website.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.website.dto.request.CreateWebsiteMediaUploadRequest;
import com.company.project.module.website.dto.response.WebsiteMediaAssetResponse;
import com.company.project.module.website.dto.response.WebsiteMediaUploadResponse;
import com.company.project.module.website.service.WebsiteMediaService;
import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.WebsiteInput;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/website")
public class WebsiteMediaController {
    private final WebsiteMediaService service;

    @PostMapping("/media/uploads")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WebsiteMediaUploadResponse> upload(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = "Content-Type", required = false) String type,
            @RequestBody String body) {
        PostInput.query(query, Set.of());
        WebsiteInput.jsonContentType(type);
        return ApiResponse.created(service.upload(userId, clanId, CreateWebsiteMediaUploadRequest.parse(body)));
    }

    @PostMapping("/media/uploads/{uploadId}/finalize")
    public ApiResponse<WebsiteMediaAssetResponse> finalizeUpload(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long clanId,
            @PathVariable Long uploadId,
            @RequestParam MultiValueMap<String, String> query,
            @RequestBody(required = false) String body) {
        PostInput.query(query, Set.of());
        PostInput.noBody(body);
        return ApiResponse.success(service.finalizeUpload(userId, clanId, uploadId));
    }

    @GetMapping("/media/{assetId}/download")
    public ApiResponse<PrivateMediaFileResponse> ownerAssetDownload(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long clanId,
            @PathVariable Long assetId,
            @RequestParam MultiValueMap<String, String> query,
            @RequestBody(required = false) String body) {
        PostInput.query(query, Set.of("disposition"));
        PostInput.noBody(body);
        return ApiResponse.success(service.ownerAssetDownload(
                userId, clanId, assetId, PostInput.inlineDisposition(query.getFirst("disposition"))));
    }

    @GetMapping("/posts/{postId}/media/{assetId}/download")
    public ApiResponse<PrivateMediaFileResponse> ownerPostMediaDownload(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long clanId,
            @PathVariable Long postId,
            @PathVariable Long assetId,
            @RequestParam MultiValueMap<String, String> query,
            @RequestBody(required = false) String body) {
        PostInput.query(query, Set.of("disposition"));
        PostInput.noBody(body);
        return ApiResponse.success(service.ownerPostMediaDownload(
                userId, clanId, postId, assetId, PostInput.inlineDisposition(query.getFirst("disposition"))));
    }

    @GetMapping("/content/posts/{postSlug}/media/{assetId}/download")
    public ApiResponse<PrivateMediaFileResponse> memberPostMediaDownload(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long clanId,
            @PathVariable String postSlug,
            @PathVariable Long assetId,
            @RequestParam MultiValueMap<String, String> query,
            @RequestBody(required = false) String body) {
        PostInput.query(query, Set.of("disposition"));
        PostInput.noBody(body);
        return ApiResponse.success(service.memberPostMediaDownload(
                userId, clanId, postSlug, assetId, PostInput.inlineDisposition(query.getFirst("disposition"))));
    }
}
