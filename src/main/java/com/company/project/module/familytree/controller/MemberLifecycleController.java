package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.dto.request.ExpectedVersionRequest;
import com.company.project.module.familytree.dto.request.MemberMergeRequest;
import com.company.project.module.familytree.dto.response.FamilyMemberResponse;
import com.company.project.module.familytree.dto.response.MemberMergePreviewResponse;
import com.company.project.module.familytree.dto.response.MemberMergeResponse;
import com.company.project.module.familytree.service.MemberLifecycleService;
import com.fasterxml.jackson.databind.JsonNode;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/family-trees/{treeId}")
public class MemberLifecycleController {
    private final MemberLifecycleService service;

    @PostMapping("/members/{id}/archive")
    public ApiResponse<FamilyMemberResponse> archive(
            @PathVariable Long treeId,
            @PathVariable Long id,
            @Valid @RequestBody ExpectedVersionRequest request) {
        return ApiResponse.success(service.archive(treeId, id, request.getExpectedVersion(), true));
    }

    @PostMapping("/members/{id}/restore")
    public ApiResponse<FamilyMemberResponse> restore(
            @PathVariable Long treeId,
            @PathVariable Long id,
            @Valid @RequestBody ExpectedVersionRequest request) {
        return ApiResponse.success(
                service.archive(treeId, id, request.getExpectedVersion(), false));
    }

    @GetMapping("/merge-preview")
    public ApiResponse<MemberMergePreviewResponse> preview(
            @PathVariable Long treeId,
            @RequestParam Long sourceMemberId,
            @RequestParam Long targetMemberId,
            @RequestParam(defaultValue = "") Set<String> preferSourceFields) {
        return ApiResponse.success(
                service.preview(treeId, sourceMemberId, targetMemberId, preferSourceFields));
    }

    @PostMapping("/merge")
    public ApiResponse<MemberMergeResponse> merge(
            @PathVariable Long treeId, @Valid @RequestBody MemberMergeRequest request) {
        return ApiResponse.success(service.merge(treeId, request));
    }

    @GetMapping("/merge-records/{id}")
    public ApiResponse<JsonNode> recovery(@PathVariable Long treeId, @PathVariable Long id) {
        return ApiResponse.success(service.recovery(treeId, id));
    }
}
