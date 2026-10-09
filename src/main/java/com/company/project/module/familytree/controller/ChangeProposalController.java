package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.ProposalRequest;
import com.company.project.module.familytree.dto.request.ProposalReviewRequest;
import com.company.project.module.familytree.dto.response.GenealogyHistoryResponse;
import com.company.project.module.familytree.dto.response.ProposalResponse;
import com.company.project.module.familytree.service.ChangeProposalService;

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
@RequestMapping("/api/v1/family-trees/{treeId}")
public class ChangeProposalController {
    private final ChangeProposalService service;

    @PostMapping("/proposals")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ProposalResponse> propose(
            @PathVariable Long treeId, @Valid @RequestBody ProposalRequest request) {
        return ApiResponse.created(service.propose(treeId, request));
    }

    @GetMapping("/proposals/{id}")
    public ApiResponse<ProposalResponse> get(@PathVariable Long treeId, @PathVariable Long id) {
        return ApiResponse.success(service.get(treeId, id));
    }

    @GetMapping("/proposals")
    public ApiResponse<PageResponse<ProposalResponse>> list(
            @PathVariable Long treeId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(service.list(treeId, PageRequest.of(page, size, Sort.by("id"))));
    }

    @PostMapping("/proposals/{id}/review")
    public ApiResponse<ProposalResponse> review(
            @PathVariable Long treeId,
            @PathVariable Long id,
            @Valid @RequestBody ProposalReviewRequest request) {
        return ApiResponse.success(service.review(treeId, id, request));
    }

    @GetMapping("/history")
    public ApiResponse<PageResponse<GenealogyHistoryResponse>> history(
            @PathVariable Long treeId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(
                service.history(treeId, PageRequest.of(page, size, Sort.by("id").descending())));
    }
}
