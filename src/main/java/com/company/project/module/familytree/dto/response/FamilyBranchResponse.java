package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.BranchStatus;

public record FamilyBranchResponse(Long id, Long treeId, long version, String name, String description,
        Long rootMemberId, Long parentBranchId, BranchStatus status, Long headUserId, long leadershipVersion, boolean managementEnabled) {}
