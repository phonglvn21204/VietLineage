package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.dto.response.KinshipResponse.Path;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/** A validated subject -> parent -> ancestor -> parent's sibling -> spouse explanation. */
record AffinalPath(
        Long subjectId,
        Long referenceParentId,
        Long commonAncestorId,
        Long parentSiblingId,
        Long spouseId,
        ParentRole parentRole,
        String basis) {
    static Optional<AffinalPath> fromExplanation(
            Path explanation, Map<Long, Edge> edgesById, Long from, Long to) {
        if (explanation.fromMembers().size() != 5 || explanation.edgeIds().size() != 4) {
            return Optional.empty();
        }
        List<Long> members = new ArrayList<>(explanation.fromMembers());
        List<Long> edgeIds = new ArrayList<>(explanation.edgeIds());
        if (!members.get(0).equals(from) || !members.get(4).equals(to)) {
            return Optional.empty();
        }
        Edge firstEdge = edgesById.get(edgeIds.get(0));
        if (firstEdge != null && firstEdge.type() == RelationshipType.SPOUSE) {
            Collections.reverse(members);
            Collections.reverse(edgeIds);
        }
        // Normalize the supplied proof: subject -> parent -> ancestor -> parent's sibling ->
        // spouse.
        Long subjectId = members.get(0);
        Long referenceParentId = members.get(1);
        Long commonAncestorId = members.get(2);
        Long parentSiblingId = members.get(3);
        Long spouseId = members.get(4);
        Edge subjectParentEdge = edgesById.get(edgeIds.get(0));
        Edge ancestorParentEdge = edgesById.get(edgeIds.get(1));
        Edge ancestorSiblingEdge = edgesById.get(edgeIds.get(2));
        Edge spouseEdge = edgesById.get(edgeIds.get(3));
        if (!isParentEdge(subjectParentEdge, referenceParentId, subjectId)
                || !isParentEdge(ancestorParentEdge, commonAncestorId, referenceParentId)
                || !isParentEdge(ancestorSiblingEdge, commonAncestorId, parentSiblingId)
                || !isSpouseEdge(spouseEdge, parentSiblingId, spouseId)) {
            return Optional.empty();
        }
        String basis =
                List.of(subjectParentEdge, ancestorParentEdge, ancestorSiblingEdge).stream()
                        .map(Edge::kind)
                        .filter(Objects::nonNull)
                        .map(ParentageKind::name)
                        .distinct()
                        .sorted()
                        .collect(Collectors.joining("+"));
        return Optional.of(
                new AffinalPath(
                        subjectId,
                        referenceParentId,
                        commonAncestorId,
                        parentSiblingId,
                        spouseId,
                        subjectParentEdge.role(),
                        basis));
    }

    private static boolean isParentEdge(Edge edge, Long parentId, Long childId) {
        return edge != null
                && edge.isParent()
                && edge.fromMemberId().equals(parentId)
                && edge.toMemberId().equals(childId);
    }

    private static boolean isSpouseEdge(Edge edge, Long relativeId, Long spouseId) {
        return edge != null
                && edge.type() == RelationshipType.SPOUSE
                && (edge.fromMemberId().equals(relativeId) && edge.toMemberId().equals(spouseId)
                        || edge.fromMemberId().equals(spouseId)
                                && edge.toMemberId().equals(relativeId));
    }

}

