package com.company.project.module.familytree.dto.response;

import java.util.List;

public record BranchGraphResponse(Long branchId, Long branchVersion, FamilyGraphResponse graph,
        List<Marker> branches) {
    public record Marker(Long branchId, long version, String name, Long rootMemberId, Long parentBranchId,
            boolean collapsed, boolean expandable) {}
}
