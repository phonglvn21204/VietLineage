package com.company.project.module.familytree.support.kinship;

import static com.company.project.module.familytree.support.kinship.RelationshipTemporalEvaluator.eligible;
import static com.company.project.module.familytree.support.kinship.RelationshipTemporalEvaluator.pathState;

import com.company.project.module.familytree.dto.response.KinshipResponse.Path;
import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.enums.TemporalState;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Node;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.model.KinshipAnalysis;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class FamilyKinshipCalculator {
    private static final int MAX_RELATIONS = 20;
    private static final int MAX_STRUCTURAL_PATHS = 20;
    private final ParentPathKinshipCalculator parentPaths = new ParentPathKinshipCalculator();
    private final FamilyAffinityCalculator affinity = new FamilyAffinityCalculator();
    private final RelationshipTemporalEvaluator temporal;

    public KinshipAnalysis calculate(
            FamilyGraphSnapshot graph,
            Long from,
            Long to,
            LocalDate asOf,
            int depth,
            int maxPaths) {
        if (from.equals(to)) {
            return new KinshipAnalysis(List.of(), false, false);
        }
        Map<Long, TemporalState> states = evaluateEdgeStates(graph, asOf);
        var structural =
                parentPaths.calculate(
                        graph,
                        from,
                        to,
                        depth,
                        MAX_STRUCTURAL_PATHS,
                        e -> e.isParent() && eligible(e, states.get(e.id()), asOf));
        var parentRelations = collectNonBiologicalParentRelations(structural, states, maxPaths);
        List<Relation> result = new ArrayList<>(parentRelations.relations());
        result.addAll(collectDirectFamilyRelations(graph, from, to, asOf, states));
        var affinityRelations = affinity.calculate(
                graph, from, to, asOf, depth, maxPaths, states, result.size());
        result.addAll(affinityRelations.relations());
        boolean limited = parentRelations.limited() || affinityRelations.limited();
        if (result.size() > MAX_RELATIONS) {
            result = new ArrayList<>(result.subList(0, MAX_RELATIONS));
            limited = true;
        }
        return new KinshipAnalysis(result, limited, false);
    }

    private Map<Long, TemporalState> evaluateEdgeStates(FamilyGraphSnapshot graph, LocalDate asOf) {
        Map<Long, TemporalState> states = new HashMap<>();
        for (var edge : graph.edges()) {
            states.put(
                    edge.id(),
                    temporal.evaluate(
                            edge,
                            asOf,
                            graph.nodes().get(edge.fromMemberId()),
                            graph.nodes().get(edge.toMemberId())));
        }
        return states;
    }

    private KinshipAnalysis collectNonBiologicalParentRelations(
            KinshipAnalysis structural,
            Map<Long, TemporalState> states, int maxPaths) {
        boolean limited = structural.limited();
        List<Relation> result = new ArrayList<>();
        for (var relation : structural.relations()) {
            if (relation.basis().equals("BIOLOGICAL")) {
                continue;
            }
            limited |= relation.explanationsTruncated();
            Map<TemporalState, List<Path>> periods = new LinkedHashMap<>();
            for (var path : relation.paths()) {
                TemporalState state = pathState(path.edgeIds(), states);
                periods.computeIfAbsent(state, k -> new ArrayList<>())
                        .add(
                                new Path(
                                        path.commonAncestorId(),
                                        path.fromMembers(),
                                        path.toMembers(),
                                        path.edgeIds(),
                                        state.name()));
            }
            for (var period : periods.entrySet()) {
                var paths = period.getValue();
                String suffix =
                        period.getKey() == TemporalState.HISTORICAL ? " (quan hệ lịch sử)" : "";
                if (!relation.type().equals("PARENT") && !relation.type().equals("CHILD")) {
                    suffix = " (tuyến gia đình được ghi nhận)" + suffix;
                }
                result.add(
                        relation.toBuilder()
                                .fromCallsTo(relation.fromCallsTo() + suffix)
                                .toCallsFrom(relation.toCallsFrom() + suffix)
                                .temporalState(period.getKey().name())
                                .commonAncestorIds(
                                        paths.stream()
                                                .map(Path::commonAncestorId)
                                                .filter(Objects::nonNull)
                                                .distinct()
                                                .toList())
                                .paths(paths.stream().limit(maxPaths).toList())
                                .explanationsTruncated(
                                        paths.size() > maxPaths || relation.explanationsTruncated())
                                .build());
            }
        }
        return new KinshipAnalysis(result, limited, false);
    }

    private List<Relation> collectDirectFamilyRelations(
            FamilyGraphSnapshot graph, Long from, Long to,
            LocalDate asOf, Map<Long, TemporalState> states) {
        List<Relation> result = new ArrayList<>();
        for (var edge : graph.edges()) {
            boolean forward = edge.fromMemberId().equals(from) && edge.toMemberId().equals(to);
            boolean reverse = edge.fromMemberId().equals(to) && edge.toMemberId().equals(from);
            if ((!forward && !reverse) || !eligible(edge, states.get(edge.id()), asOf)) {
                continue;
            }
            String fromCallsTo;
            String toCallsFrom;
            String type;
            String basis;
            TemporalState state = states.get(edge.id());
            String historical =
                    state == TemporalState.INACTIVE || state == TemporalState.HISTORICAL
                            ? " (quan hệ lịch sử)"
                            : "";
            if (edge.isPartnership()) {
                type = "PARTNERSHIP";
                basis = edge.type().name();
                fromCallsTo = partnerWord(edge, graph.nodes().get(to)) + historical;
                toCallsFrom = partnerWord(edge, graph.nodes().get(from)) + historical;
            } else if (edge.type() == RelationshipType.GUARDIAN
                    || edge.type() == RelationshipType.FOSTER_CARE) {
                type = edge.type().name();
                basis = type;
                String carer = type.equals("GUARDIAN") ? "người giám hộ" : "người nuôi dưỡng";
                String ward =
                        type.equals("GUARDIAN") ? "người được giám hộ" : "người được nuôi dưỡng";
                fromCallsTo = (forward ? ward : carer) + historical;
                toCallsFrom = (forward ? carer : ward) + historical;
            } else if ((edge.type() == RelationshipType.SIBLING_ASSERTION
                            || edge.type() == RelationshipType.ANCESTOR_ASSERTION)
                    && edge.kind() != null
                    && edge.kind() != ParentageKind.BIOLOGICAL) {
                type = edge.type().name();
                basis = "ASSERTION+" + edge.kind();
                fromCallsTo = toCallsFrom = "quan hệ gia đình theo nguồn";
            } else {
                continue;
            }
            result.add(
                    Relation.builder()
                            .type(type)
                            .basis(basis)
                            .fromCallsTo(fromCallsTo)
                            .toCallsFrom(toCallsFrom)
                            .temporalState(history(state).name())
                            .paths(
                                    List.of(
                                            new Path(
                                                    null,
                                                    List.of(from),
                                                    List.of(to),
                                                    List.of(edge.id()),
                                                    history(state).name())))
                            .build());
        }
        return result;
    }

    private TemporalState history(TemporalState state) {
        return state == TemporalState.INACTIVE ? TemporalState.HISTORICAL : state;
    }

    private String partnerWord(Edge edge, Node person) {
        return edge.type() == RelationshipType.PARTNER
                ? "bạn đời"
                : person.gender() == Gender.MALE
                        ? "chồng"
                        : person.gender() == Gender.FEMALE ? "vợ" : "phối ngẫu";
    }

}
