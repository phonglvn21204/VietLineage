package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.BranchRequest;
import com.company.project.module.familytree.dto.response.BranchGraphResponse;
import com.company.project.module.familytree.dto.response.FamilyBranchResponse;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.BranchExpansionKind;
import org.springframework.data.domain.Pageable;

public interface FamilyBranchService {
    FamilyBranchResponse management(Long treeId, Long branchId, long expectedVersion, boolean enabled);
    FamilyBranchResponse create(Long treeId, BranchRequest request);
    FamilyBranchResponse patch(Long treeId, Long branchId, BranchRequest request);
    FamilyBranchResponse get(Long treeId, Long branchId);
    PageResponse<FamilyBranchResponse> list(Long treeId, BranchStatus status, Long parentBranchId, Pageable pageable);
    BranchGraphResponse graph(Long treeId, Long branchId, Long focusMemberId, int depth, int maxNodes, int maxEdges,
            Long expectedVersion, long afterRootId);
    BranchGraphResponse expandMember(Long treeId, Long memberId, BranchExpansionKind kind,
            long expectedVersion, long afterRelationshipId, int limit);
}
