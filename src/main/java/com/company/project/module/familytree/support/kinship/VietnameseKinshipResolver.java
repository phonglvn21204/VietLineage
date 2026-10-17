package com.company.project.module.familytree.support.kinship;

import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.addMissing;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.familySuffix;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.inQueryDirection;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.parentSiblingDescription;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.peerQualifier;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.peerWord;
import static com.company.project.module.familytree.support.kinship.KinshipAddressFormatter.withDescriptions;
import static com.company.project.module.familytree.support.kinship.KinshipProofReader.isSameGenerationCousin;
import static com.company.project.module.familytree.support.kinship.KinshipVocabularyTerms.juniorAddress;
import static com.company.project.module.familytree.support.kinship.KinshipVocabularyTerms.selectParentSiblingSpouseTitle;
import static com.company.project.module.familytree.support.kinship.KinshipVocabularyTerms.selectParentSiblingTitle;

import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipPolicy;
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
                graph.juniorAddress().name().toLowerCase(Locale.ROOT), "v2");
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

    private boolean isPeerRelation(Relation relation) {
        return SIBLING_TYPES.contains(relation.type()) || isSameGenerationCousin(relation);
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
        RelativeOrder orderBetweenBranches = proofs.branchOrder(graph, from, to, relation);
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
