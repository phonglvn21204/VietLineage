package com.company.project.module.familytree.support;

import com.company.project.module.familytree.dto.request.MemberSearchRequest;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.enums.KinshipMode;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.TemporalState;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.support.kinship.BloodKinshipCalculator;
import com.company.project.module.familytree.support.kinship.FamilyKinshipCalculator;
import com.company.project.module.familytree.support.kinship.RelationshipTemporalEvaluator;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

@Component
@RequiredArgsConstructor
public class MemberGraphFilter {
    private static final int MAX_CANDIDATES = 1_000;
    private static final int MAX_WALK_STATES = 40_000;

    private final BloodKinshipCalculator blood;
    private final FamilyKinshipCalculator family;
    private final RelationshipTemporalEvaluator temporal;

    public boolean requested(MemberSearchRequest request) {
        return request.getReferenceMemberId() != null || request.getRootMemberId() != null;
    }

    public Result apply(FamilyGraphSnapshot graph, MemberSearchRequest request) {
        Set<Long> ids = new LinkedHashSet<>(graph.nodes().keySet());
        Map<Long, List<Integer>> distances = Map.of();
        boolean limited = graph.limitReached();
        if (request.getDirection() != null) {
            var result = walk(graph, request.getReferenceMemberId(), request.getDirection(), request);
            ids.retainAll(result.ids());
            ids.remove(request.getReferenceMemberId());
            limited |= result.limited();
        }
        if (request.getRootMemberId() != null) {
            var result = filterByGeneration(graph, request);
            ids.retainAll(result.ids());
            distances = result.distances();
            limited |= result.limited();
        }
        if (request.getRelationType() != null) {
            var result = filterByRelationType(graph, request, ids);
            ids.retainAll(result.ids());
            limited |= result.limited();
        }
        return new Result(Set.copyOf(ids), distances, limited);
    }

    private Result filterByGeneration(FamilyGraphSnapshot graph, MemberSearchRequest request) {
        var result = walk(graph, request.getRootMemberId(), GraphDirection.DESCENDANTS, request);
        Set<Long> matching = new HashSet<>();
        int minGeneration = request.getGenerationFrom() == null ? 0 : request.getGenerationFrom();
        int maxGeneration = request.getGenerationTo() == null ? request.getMaxDepth() : request.getGenerationTo();
        result.distances()
                .forEach(
                        (id, values) -> {
                            if (values.stream().anyMatch(n -> n >= minGeneration && n <= maxGeneration)) {
                                matching.add(id);
                            }
                        });
        return new Result(matching, result.distances(), result.limited());
    }

    private Result filterByRelationType(
            FamilyGraphSnapshot graph, MemberSearchRequest request, Set<Long> ids) {
        boolean limited = false;
        var matching = new HashSet<Long>();
        int candidates = 0;
        // shortcut: pair calculations stop at MAX_CANDIDATES; add a bulk ancestor index if measured demand requires it.
        for (var id : ids) {
            if (++candidates > MAX_CANDIDATES) {
                limited = true;
                break;
            }
            if (id.equals(request.getReferenceMemberId())) {
                continue;
            }
            var bloodAnalysis = blood.calculate(graph, request.getReferenceMemberId(), id, request.getMaxDepth(), 1);
            limited |= bloodAnalysis.limited();
            var relations = new ArrayList<>(bloodAnalysis.relations());
            if (request.getMode() == KinshipMode.FAMILY) {
                var familyAnalysis =
                        family.calculate(
                                graph,
                                request.getReferenceMemberId(),
                                id,
                                request.getAsOf(),
                                request.getMaxDepth(),
                                1);
                limited |= familyAnalysis.limited();
                relations.addAll(familyAnalysis.relations());
            }
            if (relations.stream().anyMatch(v -> request.getRelationType().equals(v.type()))) {
                matching.add(id);
            }
        }
        return new Result(matching, Map.of(), limited);
    }

    private Result walk(
            FamilyGraphSnapshot graph,
            Long start,
            GraphDirection direction,
            MemberSearchRequest request) {
        Map<Long, List<Long>> adjacency = buildAdjacency(graph, direction, request);
        record Step(Long id, int depth) {}
        var queue = new ArrayDeque<Step>();
        var seen = new HashSet<Step>();
        var values = new LinkedHashMap<Long, SortedSet<Integer>>();
        queue.add(new Step(start, 0));
        seen.add(new Step(start, 0));
        boolean limited = false;
        while (!queue.isEmpty()) {
            var step = queue.remove();
            values.computeIfAbsent(step.id(), k -> new TreeSet<>()).add(step.depth());
            for (var next : adjacency.getOrDefault(step.id(), List.of())) {
                if (step.depth() >= request.getMaxDepth() || seen.size() >= MAX_WALK_STATES) {
                    limited = true;
                    continue;
                }
                var nextStep = new Step(next, step.depth() + 1);
                if (seen.add(nextStep)) {
                    queue.add(nextStep);
                }
            }
        }
        Map<Long, List<Integer>> distances = new LinkedHashMap<>();
        values.forEach((k, v) -> distances.put(k, List.copyOf(v)));
        return new Result(distances.keySet(), Collections.unmodifiableMap(distances), limited);
    }

    private Map<Long, List<Long>> buildAdjacency(
            FamilyGraphSnapshot graph, GraphDirection direction, MemberSearchRequest request) {
        Map<Long, List<Long>> adjacency = new HashMap<>();
        for (var edge : graph.edges()) {
            if (edge.isParent()
                    && (request.getMode() == KinshipMode.BLOOD
                            ? edge.kind() == ParentageKind.BIOLOGICAL
                            : usable(graph, edge, request))) {
                adjacency
                        .computeIfAbsent(
                                direction == GraphDirection.DESCENDANTS
                                        ? edge.fromMemberId()
                                        : edge.toMemberId(),
                                k -> new ArrayList<>())
                        .add(
                                direction == GraphDirection.DESCENDANTS
                                        ? edge.toMemberId()
                                        : edge.fromMemberId());
            }
        }
        return adjacency;
    }

    private boolean usable(
            FamilyGraphSnapshot graph, FamilyGraphSnapshot.Edge edge, MemberSearchRequest request) {
        var state =
                temporal.evaluate(
                        edge,
                        request.getAsOf(),
                        graph.nodes().get(edge.fromMemberId()),
                        graph.nodes().get(edge.toMemberId()));
        return state != TemporalState.INACTIVE
                && (request.getAsOf() == null || state != TemporalState.HISTORICAL);
    }

    public record Result(Set<Long> ids, Map<Long, List<Integer>> distances, boolean limited) {}
}
