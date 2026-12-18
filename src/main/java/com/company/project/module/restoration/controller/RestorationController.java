package com.company.project.module.restoration.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.restoration.dto.response.RestorationResponse;
import com.company.project.module.restoration.dto.response.RestorationUploadResponse;
import com.company.project.module.restoration.dto.response.RestorationUsageResponse;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.restoration.service.RestorationService;
import com.company.project.module.restoration.validator.RestorationInput;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.subscription.validator.SubscriptionInput;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}")
public class RestorationController {
    private final RestorationService service;

    @PostMapping("/restoration-uploads")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<RestorationUploadResponse> upload(@PathVariable Long clanId, @RequestBody String body,
            @RequestHeader("Content-Type") String type) {
        SubscriptionInput.contentType(type);
        return ApiResponse.created(service.upload(clanId, RestorationInput.upload(body)));
    }

    @PostMapping("/restoration-uploads/{uploadId}/finalize")
    public ApiResponse<RestorationUploadResponse> finalizeUpload(@PathVariable Long clanId, @PathVariable Long uploadId,
            @RequestBody String body, @RequestHeader("Content-Type") String type) {
        SubscriptionInput.contentType(type);
        return ApiResponse.success(service.finalizeUpload(clanId, uploadId, RestorationInput.version(body)));
    }

    @GetMapping("/restoration-uploads/{uploadId}")
    public ApiResponse<RestorationUploadResponse> uploadStatus(@PathVariable Long clanId, @PathVariable Long uploadId) {
        return ApiResponse.success(service.uploadStatus(clanId, uploadId));
    }

    @PostMapping("/restoration-requests")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<RestorationResponse> create(@PathVariable Long clanId, @RequestBody String body,
            @RequestHeader("Content-Type") String type, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        SubscriptionInput.contentType(type);
        return ApiResponse.<RestorationResponse>builder().status(202).message("Accepted")
                .data(service.create(clanId, RestorationInput.create(body), key)).timestamp(LocalDateTime.now()).build();
    }

    @PostMapping("/restoration-requests/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<RestorationResponse> retry(@PathVariable Long clanId, @PathVariable Long id,
            @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.<RestorationResponse>builder().status(202).message("Accepted")
                .data(service.retry(clanId, id, key)).timestamp(LocalDateTime.now()).build();
    }

    @GetMapping("/restoration-requests")
    public ApiResponse<PageResponse<RestorationResponse>> list(@PathVariable Long clanId,
            @RequestParam(required = false) RestorationStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.list(clanId, status, page, size));
    }

    @GetMapping("/restoration-requests/{id}")
    public ApiResponse<RestorationResponse> detail(@PathVariable Long clanId, @PathVariable Long id) {
        return ApiResponse.success(service.detail(clanId, id));
    }

    @PostMapping("/restoration-requests/{id}/cancel")
    public ApiResponse<RestorationResponse> cancel(@PathVariable Long clanId, @PathVariable Long id,
            @RequestBody String body, @RequestHeader("Content-Type") String type) {
        SubscriptionInput.contentType(type);
        return ApiResponse.success(service.cancel(clanId, id, RestorationInput.version(body)));
    }

    @GetMapping("/restoration-requests/{id}/original")
    public ApiResponse<PrivateMediaFileResponse> original(@PathVariable Long clanId, @PathVariable Long id) {
        return ApiResponse.success(service.download(clanId, id, true));
    }

    @PostMapping("/restoration-requests/{id}/album")
    public ApiResponse<RestorationResponse> saveToAlbum(@PathVariable Long clanId, @PathVariable Long id,
            @RequestBody String body, @RequestHeader("Content-Type") String type) {
        SubscriptionInput.contentType(type);
        return ApiResponse.success(service.saveToAlbum(clanId, id, RestorationInput.album(body)));
    }

    @GetMapping("/restoration-requests/{id}/result")
    public ApiResponse<PrivateMediaFileResponse> result(@PathVariable Long clanId, @PathVariable Long id) {
        return ApiResponse.success(service.download(clanId, id, false));
    }

    @GetMapping("/restoration-usage")
    public ApiResponse<RestorationUsageResponse> usage(@PathVariable Long clanId,
            @RequestParam(required = false) Long periodId) {
        return ApiResponse.success(service.usage(clanId, periodId));
    }
}
