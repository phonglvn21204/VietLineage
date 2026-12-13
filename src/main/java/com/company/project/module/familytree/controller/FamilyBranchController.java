package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.response.BranchGraphResponse;
import com.company.project.module.familytree.dto.response.FamilyBranchResponse;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.BranchExpansionKind;
import com.company.project.module.familytree.service.FamilyBranchService;
import com.company.project.module.familytree.validator.BranchInput;
import com.company.project.module.familytree.validator.RequestParameterAllowlist;
import com.fasterxml.jackson.databind.JsonNode;
import com.company.project.module.familytree.dto.request.BranchManagementRequest;
import jakarta.validation.constraints.Max;
import org.springframework.web.bind.annotation.PutMapping;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;
import java.util.Set;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/v1/family-trees/{treeId}")
public class FamilyBranchController {
    private final FamilyBranchService service;

    @PutMapping("/branches/{branchId}/management")
    public ApiResponse<FamilyBranchResponse> management(@PathVariable Long treeId, @PathVariable Long branchId,
            @RequestBody JsonNode body) {
        BranchManagementRequest request = BranchManagementRequest.fromJson(body);
        return ApiResponse.success(service.management(treeId, branchId, request.expectedVersion(), request.enabled()));
    }

    @PostMapping("/branches")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FamilyBranchResponse> create(@PathVariable Long treeId, @RequestBody JsonNode body) {
        return ApiResponse.success(service.create(treeId, BranchInput.parse(body, false)));
    }

    @PatchMapping("/branches/{branchId}")
    public ApiResponse<FamilyBranchResponse> patch(@PathVariable Long treeId, @PathVariable Long branchId,
            @RequestBody JsonNode body) {
        return ApiResponse.success(service.patch(treeId, branchId, BranchInput.parse(body, true)));
    }

    @GetMapping("/branches/{branchId}")
    public ApiResponse<FamilyBranchResponse> get(@PathVariable Long treeId, @PathVariable Long branchId) {
        return ApiResponse.success(service.get(treeId, branchId));
    }

    @GetMapping("/branches")
    public ApiResponse<PageResponse<FamilyBranchResponse>> list(@PathVariable Long treeId,
            @RequestParam(required = false) BranchStatus status,
            @RequestParam(required = false) Long parentBranchId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(parameters, Set.of("status", "parentBranchId", "page", "size"),
                "Unsupported branch parameter");
        return ApiResponse.success(service.list(treeId, status, parentBranchId, PageRequest.of(page, size, Sort.by("id"))));
    }

    @GetMapping("/branch-graph")
    public ApiResponse<BranchGraphResponse> overview(@PathVariable Long treeId,
            @RequestParam(required = false) Long focusMemberId,
            @RequestParam(defaultValue = "3") @Min(0) @Max(20) int depth,
            @RequestParam(defaultValue = "500") @Min(1) @Max(1000) int maxNodes,
            @RequestParam(defaultValue = "1000") @Min(1) @Max(4000) int maxEdges,
            @RequestParam(required = false) @Min(0) Long expectedVersion,
            @RequestParam(defaultValue = "0") @Min(0) long afterRootId,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(parameters, Set.of("focusMemberId", "depth", "maxNodes", "maxEdges", "expectedVersion", "afterRootId"),
                "Unsupported branch graph parameter");
        return ApiResponse.success(service.graph(treeId, null, focusMemberId, depth, maxNodes, maxEdges, expectedVersion, afterRootId));
    }

    @GetMapping("/branches/{branchId}/graph")
    public ApiResponse<BranchGraphResponse> expand(@PathVariable Long treeId, @PathVariable Long branchId,
            @RequestParam(defaultValue = "2") @Min(0) @Max(20) int depth,
            @RequestParam(defaultValue = "500") @Min(1) @Max(1000) int maxNodes,
            @RequestParam(defaultValue = "1000") @Min(1) @Max(4000) int maxEdges,
            @RequestParam(required = false) @Min(0) Long expectedVersion,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(parameters, Set.of("depth", "maxNodes", "maxEdges", "expectedVersion"),
                "Unsupported branch graph parameter");
        return ApiResponse.success(service.graph(treeId, branchId, null, depth, maxNodes, maxEdges, expectedVersion, 0));
    }

    @GetMapping("/branch-graph/members/{memberId}/expand")
    public ApiResponse<BranchGraphResponse> expandMember(@PathVariable Long treeId, @PathVariable Long memberId,
            @RequestParam(defaultValue = "CHILDREN") BranchExpansionKind kind,
            @RequestParam @Min(0) long expectedVersion,
            @RequestParam(defaultValue = "0") @Min(0) long afterRelationshipId,
            @RequestParam(defaultValue = "100") @Min(1) @Max(500) int limit,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(parameters, Set.of("kind", "expectedVersion", "afterRelationshipId", "limit"),
                "Unsupported member expansion parameter");
        return ApiResponse.success(service.expandMember(treeId, memberId, kind, expectedVersion, afterRelationshipId, limit));
    }
}
