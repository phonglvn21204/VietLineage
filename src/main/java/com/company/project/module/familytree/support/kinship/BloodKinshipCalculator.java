package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.dto.response.KinshipResponse.Path;
import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.model.KinshipAnalysis;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Biological parent paths and recorded blood assertions, ordered by structural priority. */
@Component
public class BloodKinshipCalculator {
    private static final int MAX_RELATIONS = 20;
    private final ParentPathKinshipCalculator parentPaths = new ParentPathKinshipCalculator();

    public KinshipAnalysis calculate(
            FamilyGraphSnapshot graph, Long from, Long to, int depth, int explanations) {
        KinshipAnalysis structural = parentPaths.calculate(graph, from, to, depth, explanations,
                edge -> edge.isParent() && edge.kind() == ParentageKind.BIOLOGICAL);
        if (from.equals(to)) {
            return structural;
        }
        List<Relation> result = new ArrayList<>(structural.relations());
        boolean conflict = addRecordedAssertions(graph, from, to, result);
        return sortAndLimitRelations(result, structural.limited(), conflict);
    }

    private boolean addRecordedAssertions(
            FamilyGraphSnapshot graph, Long from, Long to, List<Relation> result) {
        boolean conflict = false;
        for (var edge : graph.edges()) {
            if (edge.kind() != null && edge.kind() != ParentageKind.BIOLOGICAL) {
                continue;
            }
            boolean forward = edge.fromMemberId().equals(from) && edge.toMemberId().equals(to);
            boolean reverse = edge.fromMemberId().equals(to) && edge.toMemberId().equals(from);
            if (!forward && !reverse) {
                continue;
            }
            if (edge.type() != RelationshipType.SIBLING_ASSERTION
                    && edge.type() != RelationshipType.ANCESTOR_ASSERTION) {
                continue;
            }
            boolean compatible = result.isEmpty()
                    || result.stream().anyMatch(relation -> isAssertionCompatible(edge, relation, forward));
            conflict |= !compatible;
            result.add(recordedAssertionRelation(edge, from, to, forward));
        }
        return conflict;
    }

    private Relation recordedAssertionRelation(
            Edge edge, Long from, Long to, boolean forward) {
        var relation = Relation.builder()
                .basis("ASSERTION")
                .paths(List.of(new Path(null, List.of(from), List.of(to),
                        List.of(edge.id()), "NOT_APPLICABLE")))
                .missingFacts(List.of("ASSERTION_WITHOUT_PARENT_PATH"))
                .temporalState("NOT_APPLICABLE");
        if (edge.type() == RelationshipType.SIBLING_ASSERTION) {
            return relation.type("ASSERTED_SIBLINGS")
                    .fromCallsTo("người cùng thế hệ (chưa rõ thứ bậc) được ghi nhận")
                    .toCallsFrom("người cùng thế hệ (chưa rõ thứ bậc) được ghi nhận")
                    .build();
        }
        String ancestor = edge.assertedGenerations() == null
                ? "tổ tiên được ghi nhận"
                : "tổ tiên cách " + edge.assertedGenerations() + " thế hệ (theo nguồn)";
        if (forward) {
            return relation.type("ASSERTED_ANCESTOR")
                    .fromCallsTo("hậu duệ được ghi nhận")
                    .toCallsFrom(ancestor)
                    .fromUp(0)
                    .toUp(edge.assertedGenerations())
                    .build();
        }
        return relation.type("ASSERTED_DESCENDANT")
                .fromCallsTo(ancestor)
                .toCallsFrom("hậu duệ được ghi nhận")
                .fromUp(edge.assertedGenerations())
                .toUp(0)
                .build();
    }

    private boolean isAssertionCompatible(
            Edge assertion, Relation relation, boolean forward) {
        if (assertion.type() == RelationshipType.SIBLING_ASSERTION) {
            return relation.fromUp() != null && relation.fromUp() == 1 && relation.toUp() == 1;
        }
        Integer ancestorDistance = forward ? relation.fromUp() : relation.toUp();
        Integer descendantDistance = forward ? relation.toUp() : relation.fromUp();
        return ancestorDistance != null && ancestorDistance == 0
                && (assertion.assertedGenerations() == null
                        || assertion.assertedGenerations().equals(descendantDistance));
    }

    private KinshipAnalysis sortAndLimitRelations(List<Relation> result, boolean limited, boolean conflict) {
        result.sort(
                Comparator.comparingInt(this::rank)
                        .thenComparingInt(
                                r ->
                                        (r.fromUp() == null ? 100 : r.fromUp())
                                                + (r.toUp() == null ? 100 : r.toUp())));
        if (result.size() > MAX_RELATIONS) {
            result = new ArrayList<>(result.subList(0, MAX_RELATIONS));
            limited = true;
        }
        return new KinshipAnalysis(result, limited, conflict);
    }

    private int rank(Relation r) {
        return switch (r.type()) {
            case "SAME_PERSON", "PARENT", "CHILD" -> 0;
            case "ANCESTOR", "DESCENDANT" -> 1;
            case "FULL_SIBLINGS", "HALF_SIBLINGS", "SHARED_PARENT", "FAMILY_SIBLINGS" -> 2;
            case "UNCLE_AUNT", "NEPHEW_NIECE" -> 3;
            case "COUSINS" -> 4;
            default -> 5;
        };
    }

}
