package com.company.project.module.familytree.support;

import com.company.project.module.familytree.dto.response.KinshipResponse.Path;
import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Applies Vietnamese addresses to proven relationships while retaining their structural meaning.
 */
@Component
@RequiredArgsConstructor
public class VietnameseKinshipResolver {
    private static final Set<String> SIBLING_TYPES =
            Set.of("FULL_SIBLINGS", "HALF_SIBLINGS", "SHARED_PARENT", "FAMILY_SIBLINGS");

    private final KinshipOrderResolver orderResolver;

    public String version(FamilyGraphSnapshot graph) {
        return "vn-"
                + graph.policy().name().toLowerCase(Locale.ROOT)
                + "-"
                + graph.vocabulary().name().toLowerCase(Locale.ROOT)
                + "-"
                + graph.juniorAddress().name().toLowerCase(Locale.ROOT)
                + "-v2";
    }

    public Relation resolve(FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        relation = withDescriptions(relation);
        if (relation.paths().isEmpty()) {
            return relation;
        }
        if (isParentSiblingSpouseRelation(relation)) {
            return resolveParentSiblingSpouse(graph, from, to, relation);
        }
        if (relation.basis() == null || relation.basis().contains("ASSERTION")) {
            return relation;
        }
        if (relation.explanationsTruncated()) {
            var missing = new ArrayList<>(relation.missingFacts());
            missing.add("ORDER_PROOFS_TRUNCATED");
            return relation.toBuilder().missingFacts(missing).build();
        }
        if (isPeerRelation(relation)) {
            return resolvePeers(graph, from, to, relation);
        }
        if (isParentSiblingRelation(relation)) {
            return resolveParentSibling(graph, from, to, relation);
        }
        return relation;
    }

    private Relation withDescriptions(Relation relation) {
        return relation.toBuilder()
                .fromToDescription(
                        relation.fromToDescription() == null
                                ? relation.fromCallsTo()
                                : relation.fromToDescription())
                .toFromDescription(
                        relation.toFromDescription() == null
                                ? relation.toCallsFrom()
                                : relation.toFromDescription())
                .build();
    }

    private boolean isPeerRelation(Relation relation) {
        return SIBLING_TYPES.contains(relation.type()) || isSameGenerationCousin(relation);
    }

    private boolean isSameGenerationCousin(Relation relation) {
        return "COUSINS".equals(relation.type())
                && Objects.equals(relation.fromUp(), relation.toUp());
    }

    private boolean isParentSiblingRelation(Relation relation) {
        return relation.fromUp() != null
                && relation.toUp() != null
                && ((relation.fromUp() == 1 && relation.toUp() == 2)
                        || (relation.fromUp() == 2 && relation.toUp() == 1));
    }

    private boolean isParentSiblingSpouseRelation(Relation relation) {
        return "AFFINITY".equals(relation.type()) && "FAMILY_PATH".equals(relation.basis());
    }

    private Relation resolvePeers(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        boolean cousins = isSameGenerationCousin(relation);
        if (cousins && graph.policy() == KinshipPolicy.DESCRIPTIVE) {
            return relation;
        }
        RelativeOrder orderBetweenBranches = resolveBranchOrder(graph, from, to, relation);
        if (orderBetweenBranches == RelativeOrder.CONFLICT) {
            return addMissing(relation, "ORDER_CONFLICT");
        }
        if (orderBetweenBranches == RelativeOrder.UNKNOWN) {
            return relation;
        }
        String qualifier = peerQualifier(relation);
        String suffix = familySuffix(relation.basis(), relation.temporalState());
        String fromCallsTo =
                peerWord(graph.nodes().get(to).gender(), orderBetweenBranches.reverse())
                        + qualifier
                        + suffix;
        String toCallsFrom =
                peerWord(graph.nodes().get(from).gender(), orderBetweenBranches)
                        + qualifier
                        + suffix;
        var missing = new LinkedHashSet<>(relation.missingFacts());
        missing.remove("SIBLING_ORDER_UNAVAILABLE");
        missing.remove("COUSIN_ORDER_POLICY_REQUIRED");
        return relation.toBuilder()
                .fromCallsTo(fromCallsTo)
                .toCallsFrom(toCallsFrom)
                .missingFacts(new ArrayList<>(missing))
                .build();
    }

    private String peerQualifier(Relation relation) {
        return switch (relation.type()) {
            case "COUSINS" -> " họ";
            case "HALF_SIBLINGS" -> " cùng một cha hoặc mẹ";
            case "SHARED_PARENT" -> " cùng cha/mẹ được ghi nhận";
            default -> "";
        };
    }

    private Relation resolveParentSibling(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        ParentSiblingContext context = buildParentSiblingContext(graph, from, to, relation);
        if (context.order() == RelativeOrder.CONFLICT) {
            return addMissing(relation, "ORDER_CONFLICT");
        }
        String description = parentSiblingDescription(context);
        String title = selectParentSiblingTitle(graph, context);
        String suffix = familySuffix(relation.basis(), relation.temporalState());
        String label = (title == null ? description : title + " (" + description + ")") + suffix;
        var missing = new LinkedHashSet<>(relation.missingFacts());
        if (context.order() != RelativeOrder.UNKNOWN) {
            missing.remove("PARENT_SIBLING_ORDER_UNAVAILABLE");
        }
        Relation result =
                relation.toBuilder()
                        .fromCallsTo(label)
                        .toCallsFrom(juniorAddress(graph) + suffix)
                        .fromToDescription(description + suffix)
                        .toFromDescription("cháu" + suffix)
                        .missingFacts(new ArrayList<>(missing))
                        .build();
        return buildBidirectionalResult(result, from, context.subjectId());
    }

    private ParentSiblingContext buildParentSiblingContext(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        boolean fromIsParentSibling = relation.fromUp() == 1;
        Long subjectId = fromIsParentSibling ? to : from;
        Long parentSiblingId = fromIsParentSibling ? from : to;
        RelativeOrder orderBetweenBranches = resolveBranchOrder(graph, from, to, relation);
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

    private RelativeOrder resolveBranchOrder(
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

    private String peerWord(Gender gender, RelativeOrder order) {
        if (order == RelativeOrder.YOUNGER) {
            return "em";
        }
        if (gender == Gender.MALE) {
            return "anh";
        }
        return gender == Gender.FEMALE ? "chị" : "anh/chị";
    }

    private String parentSiblingDescription(ParentSiblingContext context) {
        String parent =
                "PATERNAL".equals(context.side())
                        ? "cha"
                        : "MATERNAL".equals(context.side()) ? "mẹ" : "cha/mẹ";
        String sibling =
                context.order() == RelativeOrder.UNKNOWN
                        ? "anh/chị/em"
                        : peerWord(context.parentSiblingGender(), context.order());
        return sibling + " của " + parent;
    }

    private String selectParentSiblingTitle(
            FamilyGraphSnapshot graph, ParentSiblingContext context) {
        return selectTitle(graph, context, false, true);
    }

    private String selectParentSiblingSpouseTitle(
            FamilyGraphSnapshot graph, ParentSiblingContext context, Gender spouseGender) {
        boolean allowPreset =
                context.parentSiblingGender() == Gender.MALE && spouseGender == Gender.FEMALE
                        || context.parentSiblingGender() == Gender.FEMALE
                                && spouseGender == Gender.MALE;
        return selectTitle(graph, context, true, allowPreset);
    }

    private String selectTitle(
            FamilyGraphSnapshot graph,
            ParentSiblingContext context,
            boolean spouse,
            boolean allowPreset) {
        if (graph.policy() == KinshipPolicy.DESCRIPTIVE
                || (context.parentSiblingGender() != Gender.MALE
                        && context.parentSiblingGender() != Gender.FEMALE)
                || (!"PATERNAL".equals(context.side()) && !"MATERNAL".equals(context.side()))) {
            return null;
        }
        KinshipTerm olderTerm = determineParentSiblingTerm(context, RelativeOrder.OLDER, spouse);
        KinshipTerm youngerTerm =
                determineParentSiblingTerm(context, RelativeOrder.YOUNGER, spouse);
        String olderTitle = termLabel(graph, olderTerm, allowPreset);
        String youngerTitle = termLabel(graph, youngerTerm, allowPreset);
        return selectByOrder(context.order(), olderTitle, youngerTitle);
    }

    private KinshipTerm determineParentSiblingTerm(
            ParentSiblingContext context, RelativeOrder order, boolean spouse) {
        String sibling = context.parentSiblingGender() == Gender.MALE ? "BROTHER" : "SISTER";
        String termCode = context.side() + "_" + order.name() + "_" + sibling;
        if (spouse) {
            termCode += "_SPOUSE";
        }
        return KinshipTerm.valueOf(termCode);
    }

    private String selectByOrder(RelativeOrder order, String olderTitle, String youngerTitle) {
        return switch (order) {
            case OLDER -> olderTitle;
            case YOUNGER -> youngerTitle;
            case UNKNOWN -> Objects.equals(olderTitle, youngerTitle) ? olderTitle : null;
            case CONFLICT -> null;
        };
    }

    private String termLabel(FamilyGraphSnapshot graph, KinshipTerm term, boolean allowPreset) {
        String override = graph.termOverrides().get(term);
        if (override != null) {
            return override;
        }
        if (!allowPreset) {
            return null;
        }
        return KinshipVocabularyTerms.label(graph.vocabulary(), term);
    }

    private String juniorAddress(FamilyGraphSnapshot graph) {
        if (graph.policy() != KinshipPolicy.DESCRIPTIVE
                && graph.juniorAddress() == KinshipJuniorAddress.CON) {
            return "con";
        }
        return "cháu";
    }

    private String familySuffix(String basis, String temporalState) {
        String qualifier = "";
        if (basis != null && (basis.contains("ADOPTIVE") || basis.contains("LEGAL"))) {
            String kind = "pháp lý";
            if (basis.contains("ADOPTIVE")) {
                kind = basis.contains("LEGAL") ? "nuôi/pháp lý" : "nuôi";
            }
            qualifier = " (tuyến gia đình được ghi nhận: " + kind + ")";
        }
        return qualifier + ("HISTORICAL".equals(temporalState) ? " (quan hệ lịch sử)" : "");
    }

    private Relation resolveParentSiblingSpouse(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        if (relation.explanationsTruncated()) {
            return addMissing(relation, "ORDER_PROOFS_TRUNCATED");
        }
        Map<Long, Edge> edgesById = new HashMap<>();
        graph.edges().forEach(edge -> edgesById.put(edge.id(), edge));
        AffinalPath firstPath = null;
        List<RelativeOrder> orderProofs = new ArrayList<>();
        for (Path explanation : relation.paths()) {
            Optional<AffinalPath> parsed = parseAffinalPath(explanation, edgesById, from, to);
            if (parsed.isEmpty()) {
                return relation;
            }
            AffinalPath path = parsed.get();
            if (firstPath != null && !firstPath.equals(path)) {
                return relation;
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
            return relation;
        }
        RelativeOrder parentSiblingOrder = orderResolver.combine(orderProofs);
        if (parentSiblingOrder == RelativeOrder.CONFLICT) {
            return addMissing(relation, "ORDER_CONFLICT");
        }
        ParentSiblingContext context =
                new ParentSiblingContext(
                        firstPath.subjectId(),
                        firstPath.referenceParentId(),
                        firstPath.parentSiblingId(),
                        familySide(firstPath.parentRole()),
                        graph.nodes().get(firstPath.parentSiblingId()).gender(),
                        parentSiblingOrder);
        Gender spouseGender = graph.nodes().get(firstPath.spouseId()).gender();
        String title = selectParentSiblingSpouseTitle(graph, context, spouseGender);
        if (title == null) {
            return parentSiblingOrder == RelativeOrder.UNKNOWN
                    ? addMissing(relation, "PARENT_SIBLING_ORDER_UNAVAILABLE")
                    : relation;
        }
        String suffix = familySuffix(firstPath.basis(), relation.temporalState());
        String description = "phối ngẫu của " + parentSiblingDescription(context);
        String label = title + " (" + description + ")" + suffix;
        var missing = new LinkedHashSet<>(relation.missingFacts());
        if (parentSiblingOrder == RelativeOrder.UNKNOWN) {
            missing.add("PARENT_SIBLING_ORDER_UNAVAILABLE");
        }
        Relation result =
                relation.toBuilder()
                        .fromCallsTo(label)
                        .toCallsFrom(juniorAddress(graph) + suffix)
                        .fromToDescription(description + suffix)
                        .toFromDescription("cháu qua phối ngẫu" + suffix)
                        .missingFacts(new ArrayList<>(missing))
                        .build();
        return buildBidirectionalResult(result, from, firstPath.subjectId());
    }

    private Optional<AffinalPath> parseAffinalPath(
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

    private boolean isParentEdge(Edge edge, Long parentId, Long childId) {
        return edge != null
                && edge.isParent()
                && edge.fromMemberId().equals(parentId)
                && edge.toMemberId().equals(childId);
    }

    private boolean isSpouseEdge(Edge edge, Long relativeId, Long spouseId) {
        return edge != null
                && edge.type() == RelationshipType.SPOUSE
                && (edge.fromMemberId().equals(relativeId) && edge.toMemberId().equals(spouseId)
                        || edge.fromMemberId().equals(spouseId)
                                && edge.toMemberId().equals(relativeId));
    }

    private String familySide(ParentRole parentRole) {
        if (parentRole == ParentRole.FATHER) {
            return "PATERNAL";
        }
        return parentRole == ParentRole.MOTHER ? "MATERNAL" : "UNSPECIFIED";
    }

    /** Labels are assembled subject -> senior; reverse queries swap only the four label fields. */
    private Relation buildBidirectionalResult(Relation result, Long from, Long subjectId) {
        if (from.equals(subjectId)) {
            return result;
        }
        return result.toBuilder()
                .fromCallsTo(result.toCallsFrom())
                .toCallsFrom(result.fromCallsTo())
                .fromToDescription(result.toFromDescription())
                .toFromDescription(result.fromToDescription())
                .build();
    }

    private Relation addMissing(Relation relation, String fact) {
        var missing = new LinkedHashSet<>(relation.missingFacts());
        missing.add(fact);
        return relation.toBuilder().missingFacts(new ArrayList<>(missing)).build();
    }
}
