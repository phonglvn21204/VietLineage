package com.company.project.module.familytree.controller;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.dto.request.MemberSearchRequest;
import com.company.project.module.familytree.dto.response.MemberSearchPage;
import com.company.project.module.familytree.dto.response.MemberSearchResponse;
import com.company.project.module.familytree.service.FamilyMemberSearchService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import lombok.RequiredArgsConstructor;

import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/family-trees/{treeId}/members")
public class FamilyMemberSearchController {
    private static final Set<String> PARAMETERS =
            Set.of(
                    "q",
                    "page",
                    "size",
                    "gender",
                    "lifeStatus",
                    "hometown",
                    "birthYearFrom",
                    "birthYearTo",
                    "includeArchived",
                    "referenceMemberId",
                    "direction",
                    "relationType",
                    "rootMemberId",
                    "generationFrom",
                    "generationTo",
                    "mode",
                    "asOf",
                    "maxDepth");
    private final FamilyMemberSearchService service;

    @GetMapping("/search")
    public ApiResponse<MemberSearchPage> search(
            @PathVariable Long treeId,
            @Valid @ModelAttribute MemberSearchRequest request,
            @RequestParam Map<String, String> parameters) {
        allow(parameters, PARAMETERS);
        return ApiResponse.success(service.search(treeId, request));
    }

    @GetMapping("/suggestions")
    public ApiResponse<List<MemberSearchResponse>> suggestions(
            @PathVariable Long treeId,
            @RequestParam(defaultValue = "") @Size(max = 255) String q,
            @RequestParam(defaultValue = "10") @Min(1) @Max(20) int limit,
            @RequestParam Map<String, String> parameters) {
        allow(parameters, Set.of("q", "limit"));
        MemberSearchRequest request = new MemberSearchRequest();
        request.setQ(q);
        request.setSize(limit);
        return ApiResponse.success(service.search(treeId, request).getContent());
    }

    private void allow(Map<String, String> parameters, Set<String> allowed) {
        if (!allowed.containsAll(parameters.keySet())) {
            throw new BadRequestException("Unsupported search parameter");
        }
    }
}
