package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.EvidenceRequest;
import com.company.project.module.familytree.dto.request.EvidenceUploadRequest;
import com.company.project.module.familytree.dto.request.ExpectedVersionRequest;
import com.company.project.module.familytree.dto.response.EvidenceFileResponse;
import com.company.project.module.familytree.dto.response.EvidenceResponse;
import com.company.project.module.familytree.service.SourceEvidenceService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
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
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/v1/family-trees/{treeId}/evidence")
public class SourceEvidenceController {
    private final SourceEvidenceService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<EvidenceResponse> create(
            @PathVariable Long treeId, @Valid @RequestBody EvidenceRequest request) {
        return ApiResponse.created(service.create(treeId, request));
    }

    @PutMapping("/{id}")
    public ApiResponse<EvidenceResponse> update(
            @PathVariable Long treeId,
            @PathVariable Long id,
            @Valid @RequestBody EvidenceRequest request) {
        return ApiResponse.success(service.update(treeId, id, request));
    }

    @GetMapping("/{id}")
    public ApiResponse<EvidenceResponse> get(@PathVariable Long treeId, @PathVariable Long id) {
        return ApiResponse.success(service.get(treeId, id));
    }

    @GetMapping
    public ApiResponse<PageResponse<EvidenceResponse>> list(
            @PathVariable Long treeId,
            @RequestParam(required = false) Long memberId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(
                service.list(treeId, memberId, PageRequest.of(page, size, Sort.by("id"))));
    }

    @PostMapping("/{id}/upload-url")
    public ApiResponse<EvidenceFileResponse> upload(
            @PathVariable Long treeId,
            @PathVariable Long id,
            @Valid @RequestBody EvidenceUploadRequest request) {
        return ApiResponse.success(service.upload(treeId, id, request));
    }

    @PostMapping("/{id}/verify-file")
    public ApiResponse<EvidenceResponse> verify(
            @PathVariable Long treeId,
            @PathVariable Long id,
            @Valid @RequestBody ExpectedVersionRequest request) {
        return ApiResponse.success(service.verify(treeId, id, request.getExpectedVersion()));
    }

    @GetMapping("/{id}/download-url")
    public ApiResponse<EvidenceFileResponse> download(
            @PathVariable Long treeId, @PathVariable Long id) {
        return ApiResponse.success(service.download(treeId, id));
    }
}
