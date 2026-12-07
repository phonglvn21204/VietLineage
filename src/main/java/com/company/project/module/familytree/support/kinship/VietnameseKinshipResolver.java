package com.company.project.module.familytree.support.kinship;

import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.addMissing;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.familySuffix;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.inQueryDirection;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.parentSiblingDescription;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.peerQualifier;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.peerWord;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.withDescriptions;
import static com.company.project.module.familytree.support.kinship.KinshipProofReader.isSameGenerationCousin;
import static com.company.project.module.familytree.support.kinship.KinshipVocabularyTerms.ancestorTitle;
import static com.company.project.module.familytree.support.kinship.KinshipVocabularyTerms.childInLawTitle;
import static com.company.project.module.familytree.support.kinship.KinshipVocabularyTerms.collateralTitle;
import static com.company.project.module.familytree.support.kinship.KinshipVocabularyTerms.descendantTitle;
import static com.company.project.module.familytree.support.kinship.KinshipVocabularyTerms.juniorAddress;
import static com.company.project.module.familytree.support.kinship.KinshipVocabularyTerms.parentInLawTitle;
import static com.company.project.module.familytree.support.kinship.KinshipVocabularyTerms.selectParentSiblingSpouseTitle;
import static com.company.project.module.familytree.support.kinship.KinshipVocabularyTerms.selectParentSiblingTitle;

import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Applies Vietnamese addresses to proven relations while retaining their structural meaning. */
@Component
public class VietnameseKinshipResolver {
    private static final Set<String> SIBLING_TYPES =
            Set.of("FULL_SIBLINGS", "HALF_SIBLINGS", "SHARED_PARENT", "FAMILY_SIBLINGS");
    private final KinshipProofReader proofs;

    public VietnameseKinshipResolver(KinshipOrderResolver orderResolver) {
        proofs = new KinshipProofReader(orderResolver);
    }

    public String version(FamilyGraphSnapshot graph) {
        return String.join("-", "vn", graph.policy().name().toLowerCase(Locale.ROOT),
                graph.vocabulary().name().toLowerCase(Locale.ROOT),
                graph.juniorAddress().name().toLowerCase(Locale.ROOT), "v6");
    }

    public Relation resolve(FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        relation = withDescriptions(relation);
        if (relation.paths().isEmpty()) {
            return relation;
        }
        if ("PARTNERSHIP".equals(relation.type())) {
            String suffix = familySuffix(relation.basis(), relation.temporalState());
            boolean unmarried = "PARTNER".equals(relation.basis());
            String toWord = KinshipCustomTerms.partner(graph, graph.nodes().get(to).gender(), unmarried, null);
            String fromWord = KinshipCustomTerms.partner(graph, graph.nodes().get(from).gender(), unmarried, null);
            return relation.toBuilder()
                    .fromCallsTo(toWord == null ? relation.fromCallsTo() : toWord + suffix)
                    .toCallsFrom(fromWord == null ? relation.toCallsFrom() : fromWord + suffix).build();
        }
        if (isAffinalRelation(relation)) {
            return resolveAffinalRelation(graph, from, to, relation);
        }
        if (relation.basis() == null || relation.basis().contains("ASSERTION")) {
            return relation;
        }
        if (relation.explanationsTruncated()) {
            var missing = new ArrayList<>(relation.missingFacts());
            missing.add("ORDER_PROOFS_TRUNCATED");
            return relation.toBuilder().missingFacts(missing).build();
        }
        if (isExtendedDirectLine(relation)) {
            return resolveDirectLine(graph, from, to, relation);
        }
        if (isPeerRelation(relation)) {
            return resolvePeers(graph, from, to, relation);
        }
        if (isParentSiblingRelation(relation)) {
            return resolveParentSibling(graph, from, to, relation);
        }
        if (isDistantCollateral(relation)) {
            return resolveDistantCollateral(graph, from, to, relation);
        }
        return relation;
    }

    private boolean isExtendedDirectLine(Relation relation) {
        if (relation.fromUp() == null || relation.toUp() == null
                || !Set.of("ANCESTOR", "DESCENDANT", "PARENT", "CHILD").contains(relation.type())) {
            return false;
        }
        int generations = Math.max(relation.fromUp(), relation.toUp());
        return Math.min(relation.fromUp(), relation.toUp()) == 0 && generations >= 1 && generations <= 5;
    }

    private Relation resolveDirectLine(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        var roles = proofs.directLine(graph, from, to, relation);
        if (roles.isEmpty()) {
            return relation;
        }
        String suffix = familySuffix(relation.basis(), relation.temporalState());
        int generations = Math.max(relation.fromUp(), relation.toUp());
        boolean fromIsAncestor = relation.fromUp() == 0;
        // Keep the existing parent/grandparent wording (including adoptive/legal qualifiers).
        String elderDefault = generations < 3 ? (fromIsAncestor ? relation.toCallsFrom() : relation.fromCallsTo())
                : ancestorTitle(graph.vocabulary(), generations, roles.get()) + suffix;
        String youngerDefault = generations < 3 ? (fromIsAncestor ? relation.fromCallsTo() : relation.toCallsFrom())
                : descendantTitle(generations) + suffix;
        String elderCustom = KinshipCustomTerms.ancestor(graph, generations, roles.get(), null);
        String youngerCustom = KinshipCustomTerms.descendant(graph, generations,
                graph.nodes().get(fromIsAncestor ? to : from).gender(), null);
        String elder = elderCustom == null ? elderDefault : elderCustom + suffix;
        String younger = youngerCustom == null ? youngerDefault : youngerCustom + suffix;
        return relation.toBuilder()
                .fromCallsTo(fromIsAncestor ? younger : elder)
                .toCallsFrom(fromIsAncestor ? elder : younger)
                .build();
    }

    private boolean isDistantCollateral(Relation relation) {
        if (relation.fromUp() == null || relation.toUp() == null
                || !("COUSINS".equals(relation.type()) || "UNCLE_AUNT".equals(relation.type())
                        || "NEPHEW_NIECE".equals(relation.type()))) {
            return false;
        }
        int generations = Math.abs(relation.fromUp() - relation.toUp());
        return Math.min(relation.fromUp(), relation.toUp()) >= 1 && generations >= 1 && generations <= 5;
    }

    private Relation resolveDistantCollateral(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        var proof = proofs.collateral(graph, from, to, relation);
        if (proof.isEmpty()) {
            return relation;
        }
        var context = proof.get();
        RelativeOrder order = context.sibling().order();
        if (order == RelativeOrder.CONFLICT) {
            return addMissing(relation, "ORDER_CONFLICT");
        }
        int generations = Math.abs(relation.fromUp() - relation.toUp());
        boolean cousins = "COUSINS".equals(relation.type());
        String sibling = peerWord(context.sibling().parentSiblingGender(), order);
        // Structural descriptions stay stable when the query changes regional vocabulary.
        String description = sibling + (cousins ? " họ" : "") + " của "
                + ancestorTitle(KinshipVocabulary.NORTHERN, generations, context.referenceRoles());
        String title = collateralTitle(graph, context.sibling(), generations, cousins);
        String junior = (generations <= 2 ? "cháu" : descendantTitle(generations))
                + (cousins ? " họ" : "");
        String suffix = familySuffix(relation.basis(), relation.temporalState());
        var missing = new LinkedHashSet<>(relation.missingFacts());
        if (order != RelativeOrder.UNKNOWN) {
            missing.remove("PARENT_SIBLING_ORDER_UNAVAILABLE");
            missing.remove("COUSIN_ORDER_POLICY_REQUIRED");
        }
        Relation result = relation.toBuilder()
                .fromCallsTo((title == null ? description : title + " (" + description + ")") + suffix)
                .toCallsFrom(junior + suffix)
                .fromToDescription(description + suffix)
                .toFromDescription(junior + " thuộc nhánh họ hàng" + suffix)
                .missingFacts(new ArrayList<>(missing))
                .build();
        return inQueryDirection(result, from, context.subjectId());
    }

    private boolean isPeerRelation(Relation relation) {
        return SIBLING_TYPES.contains(relation.type()) || isSameGenerationCousin(relation);
    }

    private boolean isParentSiblingRelation(Relation relation) {
        return relation.fromUp() != null
                && relation.toUp() != null
                && ((relation.fromUp() == 1 && relation.toUp() == 2)
                        || (relation.fromUp() == 2 && relation.toUp() == 1));
    }

    private boolean isAffinalRelation(Relation relation) {
        return "AFFINITY".equals(relation.type()) && "FAMILY_PATH".equals(relation.basis());
    }

    private Relation resolveAffinalRelation(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        Relation inLaw = resolveParentInLaw(graph, from, to, relation);
        if (inLaw != relation) {
            return inLaw;
        }
        return resolveParentSiblingSpouse(graph, from, to, relation);
    }

    private Relation resolveParentInLaw(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        if (graph.policy() == KinshipPolicy.DESCRIPTIVE) {
            return relation;
        }
        var proof = proofs.parentInLaw(graph, from, to, relation);
        if (proof.isEmpty()) {
            return relation;
        }
        var context = proof.get();
        String suffix = familySuffix(relation.basis(), relation.temporalState());
        String parentTitle = KinshipCustomTerms.parentInLaw(graph, context.parentGender(), context.spouseGender(),
                parentInLawTitle(graph.vocabulary(), context.parentGender(), context.spouseGender())) + suffix;
        String childTitle = KinshipCustomTerms.childInLaw(graph, context.childInLawGender(), false,
                childInLawTitle(context.childInLawGender())) + suffix;
        boolean fromIsChildInLaw = context.childInLawId().equals(from);
        return relation.toBuilder()
                .fromCallsTo(fromIsChildInLaw ? parentTitle : childTitle)
                .toCallsFrom(fromIsChildInLaw ? childTitle : parentTitle)
                .build();
    }

    private Relation resolvePeers(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        boolean cousins = isSameGenerationCousin(relation);
        if (cousins && graph.policy() == KinshipPolicy.DESCRIPTIVE) {
            return relation;
        }
        RelativeOrder orderBetweenBranches = proofs.branchOrder(graph, from, to, relation);
        if (orderBetweenBranches == RelativeOrder.CONFLICT) {
            return addMissing(relation, "ORDER_CONFLICT");
        }
        if (orderBetweenBranches == RelativeOrder.UNKNOWN) {
            return relation;
        }
        String qualifier = cousins ? "" : peerQualifier(relation);
        String suffix = familySuffix(relation.basis(), relation.temporalState());
        String fromCallsTo =
                KinshipCustomTerms.peer(graph, graph.nodes().get(to).gender(), orderBetweenBranches.reverse(), cousins)
                        + qualifier
                        + suffix;
        String toCallsFrom =
                KinshipCustomTerms.peer(graph, graph.nodes().get(from).gender(), orderBetweenBranches, cousins)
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

    private Relation resolveParentSibling(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        ParentSiblingContext context = proofs.parentSibling(graph, from, to, relation);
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
        return inQueryDirection(result, from, context.subjectId());
    }

    private Relation resolveParentSiblingSpouse(
            FamilyGraphSnapshot graph, Long from, Long to, Relation relation) {
        if (relation.explanationsTruncated()) {
            return addMissing(relation, "ORDER_PROOFS_TRUNCATED");
        }
        var suppliedProof = proofs.parentSiblingSpouse(graph, from, to, relation);
        if (suppliedProof.isEmpty()) {
            return relation;
        }
        var proof = suppliedProof.get();
        RelativeOrder parentSiblingOrder = proof.order();
        if (parentSiblingOrder == RelativeOrder.CONFLICT) {
            return addMissing(relation, "ORDER_CONFLICT");
        }
        ParentSiblingContext context = proof.parentSibling(graph);
        Gender spouseGender = graph.nodes().get(proof.path().spouseId()).gender();
        String title = selectParentSiblingSpouseTitle(graph, context, spouseGender);
        if (title == null) {
            return parentSiblingOrder == RelativeOrder.UNKNOWN
                    ? addMissing(relation, "PARENT_SIBLING_ORDER_UNAVAILABLE")
                    : relation;
        }
        String suffix = familySuffix(proof.path().basis(), relation.temporalState());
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
        return inQueryDirection(result, from, context.subjectId());
    }
}
