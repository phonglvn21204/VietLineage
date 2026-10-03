package com.company.project.module.storage.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.storage.dto.request.PresignedUploadRequest;
import com.company.project.module.storage.dto.response.PresignedUploadResponse;
import com.company.project.module.storage.service.StorageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/storage")
@RequiredArgsConstructor
@Slf4j
public class StorageController {

    private final StorageService storageService;

    @PostMapping("/presigned-upload-url")
    public ApiResponse<PresignedUploadResponse> getPresignedUploadUrl(
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody PresignedUploadRequest request) {
        log.info("REST request to generate presigned upload URL: user={}, targetType={}, fileName={}",
                userId, request.getTargetType(), request.getFileName());
        return ApiResponse.success(storageService.generatePresignedUploadUrl(userId, request));
    }
}

