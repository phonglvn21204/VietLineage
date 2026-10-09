package com.company.project.module.familytree.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.MemberSearchRequest;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.enums.KinshipMode;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.TemporalState;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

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
    private final BloodKinshipCalculator blood;
    private final FamilyKinshipCalculator family;
    private final RelationshipTemporalEvaluator temporal;

    public boolean requested(MemberSearchRequest r) {
        return r.getReferenceMemberId() != null || r.getRootMemberId() != null;
    }

    public void validate(MemberSearchRequest r) {
        if ((r.getDirection() != null || r.getRelationType() != null)
                && r.getReferenceMemberId() == null) {
            throw new BadRequestException("Reference member is required");
        }
        if (r.getReferenceMemberId() != null
                && (r.getDirection() == null) == (r.getRelationType() == null)) {
            throw new BadRequestException("Choose direction or relationType");
        }
        if (r.getDirection() == GraphDirection.FAMILY) {
            throw new BadRequestException("Search direction supports ANCESTORS or DESCENDANTS");
        }
        if ((r.getGenerationFrom() != null || r.getGenerationTo() != null)
                && r.getRootMemberId() == null) {
            throw new BadRequestException("Generation requires rootMemberId");
        }
        if (r.getRootMemberId() != null
                && r.getGenerationFrom() == null
                && r.getGenerationTo() == null) {
            throw new BadRequestException("Specify generation bounds");
        }
        if (r.getGenerationFrom() != null
                && r.getGenerationTo() != null
                && r.getGenerationFrom() > r.getGenerationTo()) {
            throw new BadRequestException("Generation range is reversed");
        }
    }

    public Result apply(FamilyGraphSnapshot graph, MemberSearchRequest r) {
        Set<Long> ids = new LinkedHashSet<>(graph.nodes().keySet());
        Map<Long, List<Integer>> distances = Map.of();
        boolean limited = graph.limitReached();
        if (r.getDirection() != null) {
            var result = walk(graph, r.getReferenceMemberId(), r.getDirection(), r);
            ids.retainAll(result.ids());
            ids.remove(r.getReferenceMemberId());
            limited |= result.limited();
        }
        if (r.getRootMemberId() != null) {
            var result = walk(graph, r.getRootMemberId(), GraphDirection.DESCENDANTS, r);
            Set<Long> matching = new HashSet<>();
            int lo = r.getGenerationFrom() == null ? 0 : r.getGenerationFrom(),
                    hi = r.getGenerationTo() == null ? r.getMaxDepth() : r.getGenerationTo();
            result.distances()
                    .forEach(
                            (id, values) -> {
                                if (values.stream().anyMatch(n -> n >= lo && n <= hi)) {
                                    matching.add(id);
                                }
                            });
            ids.retainAll(matching);
            distances = result.distances();
            limited |= result.limited();
        }
        if (r.getRelationType() != null) {
            var matching = new HashSet<Long>();
            int candidates = 0;
            // ponytail: bounded pair calculations; add a bulk ancestor index only if measured
            // demand requires it.
            for (var id : ids) {
                if (++candidates > 1000) {
                    limited = true;
                    break;
                }
                if (id.equals(r.getReferenceMemberId())) {
                    continue;
                }
                var a = blood.calculate(graph, r.getReferenceMemberId(), id, r.getMaxDepth(), 1);
                limited |= a.limited();
                var relations = new ArrayList<>(a.relations());
                if (r.getMode() == KinshipMode.FAMILY) {
                    var f =
                            family.calculate(
                                    graph,
                                    r.getReferenceMemberId(),
                                    id,
                                    r.getAsOf(),
                                    r.getMaxDepth(),
                                    1);
                    limited |= f.limited();
                    relations.addAll(f.relations());
                }
                if (relations.stream().anyMatch(v -> r.getRelationType().equals(v.type()))) {
                    matching.add(id);
                }
            }
            ids.retainAll(matching);
        }
        return new Result(Set.copyOf(ids), distances, limited);
    }

    private Result walk(
            FamilyGraphSnapshot graph,
            Long start,
            GraphDirection direction,
            MemberSearchRequest r) {
        Map<Long, List<Long>> adjacency = new HashMap<>();
        for (var edge : graph.edges()) {
            if (edge.isParent()
                    && (r.getMode() == KinshipMode.BLOOD
                            ? edge.kind() == ParentageKind.BIOLOGICAL
                            : usable(graph, edge, r))) {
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
                if (step.depth() >= r.getMaxDepth() || seen.size() >= 40_000) {
                    limited = true;
                    continue;
                }
                var s = new Step(next, step.depth() + 1);
                if (seen.add(s)) {
                    queue.add(s);
                }
            }
        }
        Map<Long, List<Integer>> distances = new LinkedHashMap<>();
        values.forEach((k, v) -> distances.put(k, List.copyOf(v)));
        return new Result(distances.keySet(), Collections.unmodifiableMap(distances), limited);
    }

    private boolean usable(
            FamilyGraphSnapshot graph, FamilyGraphSnapshot.Edge edge, MemberSearchRequest r) {
        var state =
                temporal.evaluate(
                        edge,
                        r.getAsOf(),
                        graph.nodes().get(edge.fromMemberId()),
                        graph.nodes().get(edge.toMemberId()));
        return state != TemporalState.INACTIVE
                && (r.getAsOf() == null || state != TemporalState.HISTORICAL);
    }

    public record Result(Set<Long> ids, Map<Long, List<Integer>> distances, boolean limited) {}
}
