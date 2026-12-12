package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.response.FamilyBranchResponse;
import com.company.project.module.familytree.entity.FamilyBranch;
import org.springframework.stereotype.Component;

@Component
public class FamilyBranchMapper {
    public FamilyBranchResponse response(FamilyBranch branch, Long visibleRootId, Long visibleParentId) {
        return new FamilyBranchResponse(branch.getId(), branch.getTree().getId(), branch.getVersion(),
                branch.getName(), branch.getDescription(), visibleRootId, visibleParentId, branch.getStatus(),
                branch.getHeadUser() == null ? null : branch.getHeadUser().getId(), branch.getLeadershipVersion(), branch.isManagementEnabled());
    }
}
