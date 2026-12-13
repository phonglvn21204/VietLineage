package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.CreateFamilyRelationshipRequest;
import com.company.project.module.familytree.dto.response.FamilyRelationshipResponse;
import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.data.domain.Pageable;

public interface FamilyRelationshipService {
    FamilyRelationshipResponse createInBranch(Long treeId, Long branchId, CreateFamilyRelationshipRequest data);

    FamilyRelationshipResponse attachNewBranchMember(Long treeId, Long branchId,
            CreateFamilyRelationshipRequest data, Long newMemberId);

    FamilyRelationshipResponse updateInBranch(Long treeId, Long branchId, Long id, JsonNode body);

    FamilyRelationshipResponse createInClan(Long clanId, CreateFamilyRelationshipRequest data);

    FamilyRelationshipResponse updateInClan(Long clanId, Long id, JsonNode body);

    FamilyRelationshipResponse getInClan(Long clanId, Long id);

    PageResponse<FamilyRelationshipResponse> listInClan(Long clanId, Pageable page);

    FamilyRelationshipResponse create(Long treeId, CreateFamilyRelationshipRequest data);

    FamilyRelationshipResponse update(Long treeId, Long id, JsonNode body);

    FamilyRelationshipResponse get(Long treeId, Long id);

    PageResponse<FamilyRelationshipResponse> list(Long treeId, Pageable page);
}
