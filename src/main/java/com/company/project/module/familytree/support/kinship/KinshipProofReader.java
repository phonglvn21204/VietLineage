package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.dto.response.KinshipResponse.Path;
import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Node;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import java.util.ArrayList;
import java.util.Collections;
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

    Optional<DirectLineRoles> directLine(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        boolean fromIsAncestor = relation.fromUp() == 0;
        Map<Long, Edge> edgesById = new HashMap<>();
        graph.edges().forEach(edge -> edgesById.put(edge.id(), edge));
        DirectLineRoles roles = null;
        for (Path path : relation.paths()) {
            var proof = parentProof(edgesById, path, from, to, relation);
            if (proof.isEmpty()) {
                return Optional.empty();
            }
            List<Edge> branch = fromIsAncestor ? proof.get().toEdges() : proof.get().fromEdges();
            DirectLineRoles next = DirectLineRoles.fromEdges(branch);
            roles = roles == null ? next : roles.merge(next);
        }
        return Optional.ofNullable(roles);
    }

    Optional<CollateralContext> collateral(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        boolean fromIsJunior = relation.fromUp() > relation.toUp();
        Long subject = fromIsJunior ? from : to;
        Long relative = fromIsJunior ? to : from;
        int generations = Math.abs(relation.fromUp() - relation.toUp());
        Map<Long, Edge> edgesById = new HashMap<>();
        graph.edges().forEach(edge -> edgesById.put(edge.id(), edge));
        DirectLineRoles roles = null;
        Long referenceAncestor = null;
        Long referenceChild = null;
        List<RelativeOrder> orders = new ArrayList<>();
        for (Path path : relation.paths()) {
            var proof = parentProof(edgesById, path, from, to, relation);
            if (proof.isEmpty()) {
                return Optional.empty();
            }
            List<Long> juniorMembers = fromIsJunior ? path.fromMembers() : path.toMembers();
            List<Long> elderMembers = fromIsJunior ? path.toMembers() : path.fromMembers();
            List<Edge> juniorEdges = fromIsJunior ? proof.get().fromEdges() : proof.get().toEdges();
            Long ancestor = juniorMembers.get(generations);
            if (referenceAncestor == null) {
                referenceAncestor = ancestor;
                referenceChild = juniorMembers.get(generations - 1);
            }
            DirectLineRoles next = DirectLineRoles.fromEdges(juniorEdges.subList(0, generations));
            roles = roles == null ? next : roles.merge(next);
            // AGE_ORDER compares cousins in the same generation, never the young subject.
            orders.add("COUSINS".equals(relation.type()) && graph.policy() == KinshipPolicy.AGE_ORDER
                    ? orderResolver.resolveFromBirthRange(graph, relative, ancestor)
                    : orderResolver.resolve(graph, path.commonAncestorId(),
                            memberBelowCommonAncestor(elderMembers),
                            memberBelowCommonAncestor(juniorMembers)));
        }
        if (roles == null) {
            return Optional.empty();
        }
        ParentSiblingContext sibling = new ParentSiblingContext(referenceChild, referenceAncestor,
                relative, familySide(roles.ancestorRole()), graph.nodes().get(relative).gender(),
                orderResolver.combine(orders));
        return Optional.of(new CollateralContext(subject, sibling, roles));
    }

    private Optional<ParentProof> parentProof(
            Map<Long, Edge> edges, Path path, Long from, Long to, Relation relation) {
        int fromUp = relation.fromUp();
        int toUp = relation.toUp();
        if (path.commonAncestorId() == null
                || path.fromMembers().size() != fromUp + 1
                || path.toMembers().size() != toUp + 1
                || !path.fromMembers().get(0).equals(from)
                || !path.toMembers().get(0).equals(to)
                || !path.fromMembers().get(fromUp).equals(path.commonAncestorId())
                || !path.toMembers().get(toUp).equals(path.commonAncestorId())
                || path.edgeIds().size() != fromUp + toUp) {
            return Optional.empty();
        }
        var fromBranch = parentBranch(edges, path.fromMembers(), path.edgeIds().subList(0, fromUp));
        var toIds = new ArrayList<>(path.edgeIds().subList(fromUp, fromUp + toUp));
        Collections.reverse(toIds);
        var toBranch = parentBranch(edges, path.toMembers(), toIds);
        return fromBranch.isEmpty() || toBranch.isEmpty() ? Optional.empty()
                : Optional.of(new ParentProof(fromBranch.get(), toBranch.get()));
    }

    private Optional<List<Edge>> parentBranch(
            Map<Long, Edge> edges, List<Long> members, List<Long> ids) {
        List<Edge> branch = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            Edge edge = edges.get(ids.get(i));
            if (edge == null || !edge.isParent()
                    || !edge.toMemberId().equals(members.get(i))
                    || !edge.fromMemberId().equals(members.get(i + 1))) {
                return Optional.empty();
            }
            branch.add(edge);
        }
        return Optional.of(branch);
    }

    record DirectLineRoles(ParentRole branchRole, ParentRole ancestorRole) {
        static DirectLineRoles fromEdges(List<Edge> edges) {
            return new DirectLineRoles(role(edges.get(0)), role(edges.get(edges.size() - 1)));
        }

        private static ParentRole role(Edge edge) {
            return edge.role() == null ? ParentRole.UNSPECIFIED : edge.role();
        }

        DirectLineRoles merge(DirectLineRoles other) {
            return new DirectLineRoles(branchRole == other.branchRole ? branchRole : ParentRole.UNSPECIFIED,
                    ancestorRole == other.ancestorRole ? ancestorRole : ParentRole.UNSPECIFIED);
        }
    }

    record CollateralContext(Long subjectId, ParentSiblingContext sibling, DirectLineRoles referenceRoles) {}

    private record ParentProof(List<Edge> fromEdges, List<Edge> toEdges) {}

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

    record ParentInLawContext(
            Long childInLawId,
            Long spouseId,
            Long parentInLawId,
            Gender parentGender,
            Gender spouseGender,
            Gender childInLawGender) {}

    Optional<ParentInLawContext> parentInLaw(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        if (!"AFFINITY".equals(relation.type()) || !"FAMILY_PATH".equals(relation.basis())) {
            return Optional.empty();
        }
        if (relation.paths().isEmpty()) {
            return Optional.empty();
        }
        Path path = relation.paths().get(0);
        if (path.edgeIds().size() != 2 || path.fromMembers().size() != 3) {
            return Optional.empty();
        }
        Map<Long, Edge> edgesById = new HashMap<>();
        graph.edges().forEach(e -> edgesById.put(e.id(), e));
        Edge e0 = edgesById.get(path.edgeIds().get(0));
        Edge e1 = edgesById.get(path.edgeIds().get(1));
        if (e0 == null || e1 == null) {
            return Optional.empty();
        }
        Long m0 = path.fromMembers().get(0);
        Long m1 = path.fromMembers().get(1);
        Long m2 = path.fromMembers().get(2);
        if (!m0.equals(from) || !m2.equals(to)) {
            return Optional.empty();
        }
        if (e0.isPartnership() && isPartnerEdge(e0, m0, m1)
                && e1.isParent() && e1.fromMemberId().equals(m2) && e1.toMemberId().equals(m1)) {
            Node parentNode = graph.nodes().get(m2);
            Node spouseNode = graph.nodes().get(m1);
            Node childInLawNode = graph.nodes().get(m0);
            if (parentNode != null && spouseNode != null && childInLawNode != null) {
                return Optional.of(new ParentInLawContext(
                        m0, m1, m2, parentNode.gender(), spouseNode.gender(), childInLawNode.gender()));
            }
        }
        if (e0.isParent() && e0.fromMemberId().equals(m0) && e0.toMemberId().equals(m1)
                && e1.isPartnership() && isPartnerEdge(e1, m1, m2)) {
            Node parentNode = graph.nodes().get(m0);
            Node spouseNode = graph.nodes().get(m1);
            Node childInLawNode = graph.nodes().get(m2);
            if (parentNode != null && spouseNode != null && childInLawNode != null) {
                return Optional.of(new ParentInLawContext(
                        m2, m1, m0, parentNode.gender(), spouseNode.gender(), childInLawNode.gender()));
            }
        }
        return Optional.empty();
    }

    private static boolean isPartnerEdge(Edge edge, Long a, Long b) {
        return (edge.fromMemberId().equals(a) && edge.toMemberId().equals(b))
                || (edge.fromMemberId().equals(b) && edge.toMemberId().equals(a));
    }
}
