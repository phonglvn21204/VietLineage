package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.MemberPrivacyRequestBody;
import com.company.project.module.familytree.dto.request.PrivacyProcessRequest;
import com.company.project.module.familytree.dto.response.PrivacyRequestResponse;
import com.company.project.module.familytree.service.MemberPrivacyService;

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
@RequestMapping("/api/v1/family-trees/{treeId}/privacy-requests")
public class MemberPrivacyController {
    private final MemberPrivacyService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PrivacyRequestResponse> submit(
            @PathVariable Long treeId, @Valid @RequestBody MemberPrivacyRequestBody request) {
        return ApiResponse.created(service.submit(treeId, request));
    }

    @GetMapping("/{id}")
    public ApiResponse<PrivacyRequestResponse> get(
            @PathVariable Long treeId, @PathVariable Long id) {
        return ApiResponse.success(service.get(treeId, id));
    }

    @GetMapping
    public ApiResponse<PageResponse<PrivacyRequestResponse>> list(
            @PathVariable Long treeId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(service.list(treeId, PageRequest.of(page, size, Sort.by("id"))));
    }

    @PostMapping("/{id}/process")
    public ApiResponse<PrivacyRequestResponse> process(
            @PathVariable Long treeId,
            @PathVariable Long id,
            @Valid @RequestBody PrivacyProcessRequest request) {
        return ApiResponse.success(service.process(treeId, id, request));
    }
}
