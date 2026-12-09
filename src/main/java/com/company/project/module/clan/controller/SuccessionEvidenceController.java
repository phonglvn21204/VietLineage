package com.company.project.module.clan.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.clan.dto.response.SuccessionRequestResponse;
import com.company.project.module.clan.dto.response.SuccessionUploadResponse;
import com.company.project.module.clan.service.SuccessionEvidenceService;
import com.company.project.module.clan.validator.SuccessionInput;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/succession/requests/{requestId}/evidence")
public class SuccessionEvidenceController {
    private final SuccessionEvidenceService service;

    @PostMapping("/uploads")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SuccessionUploadResponse> upload(@PathVariable Long clanId, @PathVariable Long requestId,
            @RequestBody JsonNode body) {
        return ApiResponse.success(service.upload(clanId, requestId, SuccessionInput.upload(body)));
    }

    @PostMapping("/{evidenceId}/finalize")
    public ApiResponse<SuccessionRequestResponse> finalizeUpload(@PathVariable Long clanId, @PathVariable Long requestId,
            @PathVariable Long evidenceId, @RequestBody JsonNode body) {
        return ApiResponse.success(service.finalizeUpload(clanId, requestId, evidenceId,
                SuccessionInput.parse(body, "finalize").expectedVersion()));
    }

    @GetMapping("/{evidenceId}/download")
    public ApiResponse<PrivateMediaFileResponse> download(@PathVariable Long clanId, @PathVariable Long requestId,
            @PathVariable Long evidenceId) {
        return ApiResponse.success(service.download(clanId, requestId, evidenceId));
    }
}
