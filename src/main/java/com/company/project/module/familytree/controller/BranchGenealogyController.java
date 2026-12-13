package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.dto.request.BranchMemberCreateRequest;
import com.company.project.module.familytree.dto.request.CreateFamilyRelationshipRequest;
import com.company.project.module.familytree.dto.request.UpdateFamilyMemberRequest;
import com.company.project.module.familytree.dto.response.FamilyMemberResponse;
import com.company.project.module.familytree.dto.response.FamilyRelationshipResponse;
import com.company.project.module.familytree.service.FamilyMemberService;
import com.company.project.module.familytree.service.FamilyRelationshipService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/family-trees/{treeId}/branches/{branchId}")
public class BranchGenealogyController {
    private final FamilyMemberService members;
    private final FamilyRelationshipService relationships;

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FamilyMemberResponse> create(@PathVariable Long treeId, @PathVariable Long branchId,
            @Valid @RequestBody BranchMemberCreateRequest request) {
        return ApiResponse.created(members.createInBranch(treeId, branchId, request));
    }

    @PatchMapping("/members/{memberId}")
    public ApiResponse<FamilyMemberResponse> update(@PathVariable Long treeId, @PathVariable Long branchId,
            @PathVariable Long memberId, @RequestBody JsonNode body) {
        return ApiResponse.success(members.updateInBranch(treeId, branchId, memberId, UpdateFamilyMemberRequest.fromJson(body)));
    }

    @PostMapping("/relationships")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FamilyRelationshipResponse> relationship(@PathVariable Long treeId, @PathVariable Long branchId,
            @Valid @RequestBody CreateFamilyRelationshipRequest request) {
        return ApiResponse.created(relationships.createInBranch(treeId, branchId, request));
    }

    @PatchMapping("/relationships/{relationshipId}")
    public ApiResponse<FamilyRelationshipResponse> updateRelationship(@PathVariable Long treeId, @PathVariable Long branchId,
            @PathVariable Long relationshipId, @RequestBody JsonNode body) {
        return ApiResponse.success(relationships.updateInBranch(treeId, branchId, relationshipId, body));
    }
}
