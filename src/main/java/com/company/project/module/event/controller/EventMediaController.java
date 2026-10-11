package com.company.project.module.event.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.event.dto.request.EventListRequest;
import com.company.project.module.event.dto.request.EventMediaUploadRequest;
import com.company.project.module.event.dto.request.EventVersionRequest;
import com.company.project.module.event.dto.response.EventMediaChangeResponse;
import com.company.project.module.event.dto.response.EventMediaResponse;
import com.company.project.module.event.dto.response.EventMediaUploadResponse;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.service.EventMediaService;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/clans/{clanId}/events/{eventId}/media")
@RequiredArgsConstructor
public class EventMediaController {
    private final EventMediaService service;

    @PostMapping("/uploads")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<EventMediaUploadResponse> upload(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody JsonNode body) {
        noQuery(query);
        return ApiResponse.created(service.upload(userId, clanId, eventId, EventMediaUploadRequest.fromJson(body)));
    }

    @PostMapping("/uploads/{uploadId}/finalize")
    public ApiResponse<EventMediaChangeResponse> finalizeUpload(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @PathVariable Long eventId, @PathVariable Long uploadId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody JsonNode body) {
        noQuery(query);
        return ApiResponse.success(service.finalizeUpload(userId, clanId, eventId, uploadId,
                EventVersionRequest.fromJson(body).expectedVersion()));
    }

    @GetMapping
    public ApiResponse<PageResponse<EventMediaResponse>> list(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @PathVariable Long eventId, @RequestParam MultiValueMap<String, String> query) {
        EventListRequest.requireParameters(query, Set.of("page", "size"));
        EventListRequest page = EventListRequest.fromQuery(query);
        return ApiResponse.success(service.list(userId, clanId, eventId, page.page(), page.size()));
    }

    @PostMapping("/{assetId}")
    public ApiResponse<EventMediaChangeResponse> attach(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @PathVariable Long eventId, @PathVariable Long assetId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody JsonNode body) {
        noQuery(query);
        return ApiResponse.success(service.attach(userId, clanId, eventId, assetId,
                EventVersionRequest.fromJson(body).expectedVersion()));
    }

    @DeleteMapping("/{assetId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void detach(@AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long eventId,
            @PathVariable Long assetId, @RequestParam MultiValueMap<String, String> query,
            @RequestBody(required = false) JsonNode body) {
        if (body != null) {
            throw EventException.invalidRequest();
        }
        service.detach(userId, clanId, eventId, assetId, EventListRequest.deleteVersion(query));
    }

    @GetMapping("/{assetId}/download")
    public ApiResponse<PrivateMediaFileResponse> download(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @PathVariable Long eventId, @PathVariable Long assetId,
            @RequestParam MultiValueMap<String, String> query) {
        noQuery(query);
        return ApiResponse.success(service.download(userId, clanId, eventId, assetId));
    }

    private void noQuery(MultiValueMap<String, String> query) {
        EventListRequest.requireParameters(query, Set.of());
    }
}
