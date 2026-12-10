package com.company.project.module.familytree.dto.response;

import java.util.List;
import com.company.project.module.familytree.enums.BranchExpansionKind;

public record BranchGraphResponse(Long branchId, Long branchVersion, FamilyGraphResponse graph,
        List<Marker> branches, List<Continuation> continuations, Long nextRootAfterId, Expansion expansion) {
    public record Continuation(Long memberId, Long childrenAfterRelationshipId, Long partnersAfterRelationshipId) {}
    public record Expansion(Long memberId, BranchExpansionKind kind, long afterRelationshipId,
            Long nextAfterRelationshipId) {}
    public record Marker(Long branchId, long version, String name, Long rootMemberId, Long parentBranchId,
            boolean collapsed, boolean expandable) {}
}
