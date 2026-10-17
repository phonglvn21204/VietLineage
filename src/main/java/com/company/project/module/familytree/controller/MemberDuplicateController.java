package com.company.project.module.familytree.controller;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.dto.response.MemberDuplicateCandidatesResponse;
import com.company.project.module.familytree.service.MemberDuplicateService;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lombok.RequiredArgsConstructor;

import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/family-trees/{treeId}/members/{memberId}/duplicate-candidates")
public class MemberDuplicateController {
    private final MemberDuplicateService service;

    @GetMapping
    public ApiResponse<MemberDuplicateCandidatesResponse> candidates(
            @PathVariable @Min(1) Long treeId,
            @PathVariable @Min(1) Long memberId,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit,
            @RequestParam Map<String, String> parameters) {
        if (!Set.of("limit").containsAll(parameters.keySet())) {
            throw new BadRequestException("Unsupported duplicate detection parameter");
        }
        return ApiResponse.success(service.candidates(treeId, memberId, limit));
    }
}
