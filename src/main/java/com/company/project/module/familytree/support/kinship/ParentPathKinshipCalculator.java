package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.dto.response.KinshipResponse.Path;
import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.model.KinshipAnalysis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Shared parent-path inference: enumerate independent ancestor proofs in a DAG. */
final class ParentPathKinshipCalculator {
    private static final int MAX_STATES = 5_000;
    private static final int MAX_PAIRS = 50_000;
    private static final int MAX_RELATIONS = 20;
    private final ParentPathKinshipDescriber descriptions = new ParentPathKinshipDescriber();

    KinshipAnalysis calculate(FamilyGraphSnapshot graph, Long from, Long to,
            int depth, int explanations, Predicate<Edge> eligible) {
        if (from.equals(to)) {
            return new KinshipAnalysis(
                    List.of(
                            Relation.builder()
                                    .type("SAME_PERSON")
                                    .basis("IDENTITY")
                                    .fromCallsTo("bản thân")
                                    .toCallsFrom("bản thân")
                                    .fromUp(0)
                                    .toUp(0)
                                    .temporalState("NOT_APPLICABLE")
                                    .build()),
                    false,
                    false);
        }
        var parents = indexParentsByChild(graph, eligible);
        Traversal fromAncestry = ancestors(from, parents, depth);
        Traversal toAncestry = ancestors(to, parents, depth);
        KinshipAnalysis structural = collectStructuralRelations(fromAncestry, toAncestry, parents, explanations);
        boolean limited = graph.limitReached() || fromAncestry.limited()
                || toAncestry.limited() || structural.limited();
        return new KinshipAnalysis(structural.relations(), limited, false);
    }

    private Map<Long, List<Edge>> indexParentsByChild(
            FamilyGraphSnapshot graph, Predicate<Edge> eligible) {
        Map<Long, List<Edge>> parents = new HashMap<>();
        for (var edge : graph.edges()) {
            if (eligible.test(edge)) {
                parents.computeIfAbsent(edge.toMemberId(), k -> new ArrayList<>()).add(edge);
            }
        }
        return parents;
    }

    private KinshipAnalysis collectStructuralRelations(
            Traversal fromAncestry, Traversal toAncestry,
            Map<Long, List<Edge>> parents, int explanations) {
        boolean limited = false;
        int pairs = 0;
        Map<RelationGroupKey, Group> groups = new LinkedHashMap<>();
        outer:
        for (var entry : fromAncestry.paths().entrySet()) {
            var toPaths = toAncestry.paths().get(entry.getKey());
            if (toPaths == null) {
                continue;
            }
            for (var fromPath : entry.getValue()) {
                for (var toPath : toPaths) {
                    if (++pairs > MAX_PAIRS) {
                        limited = true;
                        break outer;
                    }
                    if (hasSharedMemberBelowAncestor(fromPath, toPath)) {
                        continue;
                    }
                    Relation relation = descriptions.describe(fromPath, toPath, parents);
                    RelationGroupKey key = new RelationGroupKey(
                            fromPath.steps(), toPath.steps(),
                            fromPath.branch(), toPath.branch(), relation.basis());
                    Group group = groups.get(key);
                    if (group == null) {
                        if (groups.size() >= MAX_RELATIONS) {
                            limited = true;
                            break outer;
                        }
                        group = new Group(relation);
                        groups.put(key, group);
                    }
                    group.addProof(entry.getKey(), fromPath, toPath, explanations);
                }
            }
        }
        return new KinshipAnalysis(groups.values().stream().map(Group::toRelation).toList(), limited, false);
    }

    private boolean hasSharedMemberBelowAncestor(AncestorPath fromPath, AncestorPath toPath) {
        Set<Long> fromMembersBelowAncestor = new HashSet<>(
                fromPath.members().subList(0, fromPath.members().size() - 1));
        return toPath.members().subList(0, toPath.members().size() - 1).stream()
                .anyMatch(fromMembersBelowAncestor::contains);
    }

    private Traversal ancestors(
            Long start, Map<Long, List<Edge>> parents, int depth) {
        Map<Long, List<AncestorPath>> paths = new LinkedHashMap<>();
        ArrayDeque<AncestorPath> queue = new ArrayDeque<>();
        queue.add(new AncestorPath(List.of(start), List.of()));
        boolean limited = false;
        int states = 0, produced = 1;
        while (!queue.isEmpty()) {
            if (++states > MAX_STATES) {
                limited = true;
                break;
            }
            var path = queue.remove();
            paths.computeIfAbsent(path.ancestor(), k -> new ArrayList<>()).add(path);
            for (var edge : parents.getOrDefault(path.ancestor(), List.of())) {
                if (path.steps() >= depth || path.members().contains(edge.fromMemberId())) {
                    limited = true;
                    continue;
                }
                if (produced >= MAX_STATES) {
                    limited = true;
                    break;
                }
                produced++;
                queue.add(path.append(edge));
            }
        }
        return new Traversal(paths, limited);
    }

    record AncestorPath(List<Long> members, List<Edge> edges) {
        int steps() {
            return edges.size();
        }

        Long ancestor() {
            return members.get(members.size() - 1);
        }

        Long branch() {
            return steps() == 0 ? members.get(0) : members.get(members.size() - 2);
        }

        AncestorPath append(Edge edge) {
            var ids = new ArrayList<>(members);
            ids.add(edge.fromMemberId());
            var links = new ArrayList<>(edges);
            links.add(edge);
            return new AncestorPath(List.copyOf(ids), List.copyOf(links));
        }
    }

    private record RelationGroupKey(
            int fromDistance, int toDistance, Long fromBranch, Long toBranch, String basis) {}

    private record Traversal(Map<Long, List<AncestorPath>> paths, boolean limited) {}

    private static final class Group {
        private final Relation relation;
        private final Set<Long> ancestors = new LinkedHashSet<>();
        private final List<Path> paths = new ArrayList<>();
        private boolean truncated;

        private Group(Relation relation) {
            this.relation = relation;
        }

        private void addProof(Long commonAncestorId, AncestorPath fromPath,
                AncestorPath toPath, int explanations) {
            ancestors.add(commonAncestorId);
            if (paths.size() < explanations) {
                List<Long> edges = new ArrayList<>();
                fromPath.edges().forEach(e -> edges.add(e.id()));
                for (int i = toPath.edges().size() - 1; i >= 0; i--) {
                    edges.add(toPath.edges().get(i).id());
                }
                paths.add(
                        new Path(
                                commonAncestorId,
                                fromPath.members(),
                                toPath.members(),
                                edges,
                                "NOT_APPLICABLE"));
            } else {
                truncated = true;
            }
        }

        private Relation toRelation() {
            return relation.toBuilder()
                    .commonAncestorIds(new ArrayList<>(ancestors))
                    .paths(paths)
                    .explanationsTruncated(truncated)
                    .build();
        }
    }
}
