package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.response.ClanMemberSearchResponse;
import com.company.project.module.familytree.service.FamilyMemberSearchService;
import com.company.project.module.familytree.validator.RequestParameterAllowlist;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/clans/{clanId}/family-members")
public class ClanMemberSearchController {
    private final FamilyMemberSearchService service;

    @GetMapping
    public ApiResponse<PageResponse<ClanMemberSearchResponse>> search(
            @PathVariable @Positive Long clanId,
            @RequestParam(required = false) @Positive Long treeId,
            @RequestParam(defaultValue = "") @Size(max = 255) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(parameters, Set.of("treeId", "q", "page", "size"), "Unsupported search parameter");
        return ApiResponse.success(service.searchInClan(clanId, treeId, q, page, size));
    }
}
