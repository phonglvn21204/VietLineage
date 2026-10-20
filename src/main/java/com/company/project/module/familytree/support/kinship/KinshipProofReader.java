package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.dto.response.KinshipResponse.Path;
import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Reads roles and relative order from supplied proofs; it does not search for new kinship paths. */
final class KinshipProofReader {
    private final KinshipOrderResolver orderResolver;

    KinshipProofReader(KinshipOrderResolver orderResolver) {
        this.orderResolver = orderResolver;
    }

    ParentSiblingContext parentSibling(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        boolean fromIsParentSibling = relation.fromUp() == 1;
        Long subjectId = fromIsParentSibling ? to : from;
        Long parentSiblingId = fromIsParentSibling ? from : to;
        RelativeOrder orderBetweenBranches = branchOrder(graph, from, to, relation);
        RelativeOrder parentSiblingOrder =
                fromIsParentSibling ? orderBetweenBranches : orderBetweenBranches.reverse();
        String side = fromIsParentSibling ? relation.toSide() : relation.fromSide();
        // The reference names the first available explanation; order still combines every proof.
        Long referenceParentId = null;
        for (Path path : relation.paths()) {
            if (hasCommonAncestorBranches(path)) {
                List<Long> subjectPath =
                        fromIsParentSibling ? path.toMembers() : path.fromMembers();
                referenceParentId = memberBelowCommonAncestor(subjectPath);
                break;
            }
        }
        return new ParentSiblingContext(
                subjectId,
                referenceParentId,
                parentSiblingId,
                side,
                graph.nodes().get(parentSiblingId).gender(),
                parentSiblingOrder);
    }

    RelativeOrder branchOrder(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        if (isSameGenerationCousin(relation) && graph.policy() == KinshipPolicy.AGE_ORDER) {
            return orderResolver.resolveFromBirthRange(graph, from, to);
        }
        List<RelativeOrder> proofs = new ArrayList<>();
        for (Path path : relation.paths()) {
            if (!hasCommonAncestorBranches(path)) {
                continue;
            }
            Long fromBranchMemberId = memberBelowCommonAncestor(path.fromMembers());
            Long toBranchMemberId = memberBelowCommonAncestor(path.toMembers());
            proofs.add(
                    orderResolver.resolve(
                            graph, path.commonAncestorId(), fromBranchMemberId, toBranchMemberId));
        }
        return orderResolver.combine(proofs);
    }

    private boolean hasCommonAncestorBranches(Path path) {
        return path.commonAncestorId() != null
                && path.fromMembers().size() >= 2
                && path.toMembers().size() >= 2;
    }

    private Long memberBelowCommonAncestor(List<Long> ancestorPath) {
        return ancestorPath.get(ancestorPath.size() - 2);
    }

    Optional<ParentSiblingSpouse> parentSiblingSpouse(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        Map<Long, Edge> edgesById = new HashMap<>();
        graph.edges().forEach(edge -> edgesById.put(edge.id(), edge));
        AffinalPath firstPath = null;
        List<RelativeOrder> orderProofs = new ArrayList<>();
        for (Path explanation : relation.paths()) {
            Optional<AffinalPath> parsed = AffinalPath.fromExplanation(explanation, edgesById, from, to);
            if (parsed.isEmpty()) {
                return Optional.empty();
            }
            AffinalPath path = parsed.get();
            if (firstPath != null && !firstPath.equals(path)) {
                return Optional.empty();
            }
            firstPath = path;
            orderProofs.add(
                    orderResolver.resolve(
                            graph,
                            path.commonAncestorId(),
                            path.parentSiblingId(),
                            path.referenceParentId()));
        }
        if (firstPath == null) {
            return Optional.empty();
        }
        RelativeOrder parentSiblingOrder = orderResolver.combine(orderProofs);
        return Optional.of(new ParentSiblingSpouse(firstPath, parentSiblingOrder));
    }

    static boolean isSameGenerationCousin(Relation relation) {
        return "COUSINS".equals(relation.type())
                && Objects.equals(relation.fromUp(), relation.toUp());
    }

    private static String familySide(ParentRole parentRole) {
        if (parentRole == ParentRole.FATHER) {
            return "PATERNAL";
        }
        return parentRole == ParentRole.MOTHER ? "MATERNAL" : "UNSPECIFIED";
    }

    record ParentSiblingSpouse(AffinalPath path, RelativeOrder order) {
        ParentSiblingContext parentSibling(FamilyGraphSnapshot graph) {
            return new ParentSiblingContext(path.subjectId(), path.referenceParentId(),
                    path.parentSiblingId(), familySide(path.parentRole()),
                    graph.nodes().get(path.parentSiblingId()).gender(), order);
        }
    }
}
