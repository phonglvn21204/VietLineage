package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.AccountLinkRequest;
import com.company.project.module.familytree.dto.request.ExpectedVersionRequest;
import com.company.project.module.familytree.dto.response.AccountLinkResponse;
import com.company.project.module.familytree.service.MemberAccountLinkService;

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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/v1/family-trees/{treeId}/account-links")
public class MemberAccountLinkController {
    private final MemberAccountLinkService service;

    @GetMapping
    public ApiResponse<PageResponse<AccountLinkResponse>> list(
            @PathVariable Long treeId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(service.list(treeId, PageRequest.of(page, size, Sort.by("id"))));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AccountLinkResponse> propose(
            @PathVariable Long treeId, @Valid @RequestBody AccountLinkRequest request) {
        return ApiResponse.created(service.propose(treeId, request));
    }

    @GetMapping("/{id}")
    public ApiResponse<AccountLinkResponse> get(@PathVariable Long treeId, @PathVariable Long id) {
        return ApiResponse.success(service.get(treeId, id));
    }

    @PostMapping("/{id}/confirm")
    public ApiResponse<AccountLinkResponse> confirm(
            @PathVariable Long treeId,
            @PathVariable Long id,
            @Valid @RequestBody ExpectedVersionRequest request) {
        return ApiResponse.success(service.confirm(treeId, id, request.getExpectedVersion()));
    }

    @PostMapping("/{id}/revoke")
    public ApiResponse<AccountLinkResponse> revoke(
            @PathVariable Long treeId,
            @PathVariable Long id,
            @Valid @RequestBody ExpectedVersionRequest request) {
        return ApiResponse.success(service.revoke(treeId, id, request.getExpectedVersion()));
    }
}
