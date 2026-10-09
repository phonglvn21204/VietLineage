package com.company.project.module.familytree.support;

import com.company.project.module.familytree.dto.response.KinshipResponse.Path;
import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Enumerate ancestor paths in a DAG; an undirected shortest path cannot decide kinship. */
@Component
public class BloodKinshipCalculator {
    private static final int MAX_STATES = 5_000, MAX_PAIRS = 50_000, MAX_RELATIONS = 20;

    public Analysis calculate(
            FamilyGraphSnapshot graph, Long from, Long to, int depth, int explanations) {
        return calculate(
                graph,
                from,
                to,
                depth,
                explanations,
                e -> e.isParent() && e.kind() == ParentageKind.BIOLOGICAL,
                true);
    }

    public Analysis calculate(
            FamilyGraphSnapshot graph,
            Long from,
            Long to,
            int depth,
            int explanations,
            Predicate<FamilyGraphSnapshot.Edge> eligible,
            boolean includeBloodAssertions) {
        if (from.equals(to)) {
            return new Analysis(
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
        Map<Long, List<FamilyGraphSnapshot.Edge>> parents = new HashMap<>();
        for (var edge : graph.edges()) {
            if (eligible.test(edge)) {
                parents.computeIfAbsent(edge.toMemberId(), k -> new ArrayList<>()).add(edge);
            }
        }
        Traversal a = ancestors(from, parents, depth), b = ancestors(to, parents, depth);
        boolean limited = graph.limitReached() || a.limited() || b.limited();
        int pairs = 0;
        Map<String, Group> groups = new LinkedHashMap<>();
        outer:
        for (var entry : a.paths().entrySet()) {
            var other = b.paths().get(entry.getKey());
            if (other == null) {
                continue;
            }
            for (var pa : entry.getValue()) {
                for (var pb : other) {
                    if (++pairs > MAX_PAIRS) {
                        limited = true;
                        break outer;
                    }
                    Set<Long> lower =
                            new HashSet<>(pa.members().subList(0, pa.members().size() - 1));
                    if (pb.members().subList(0, pb.members().size() - 1).stream()
                            .anyMatch(lower::contains)) {
                        continue;
                    }
                    Relation relation = describe(graph, pa, pb, parents);
                    String key =
                            pa.steps()
                                    + ":"
                                    + pb.steps()
                                    + ":"
                                    + pa.branch()
                                    + ":"
                                    + pb.branch()
                                    + ":"
                                    + relation.basis();
                    Group group = groups.get(key);
                    if (group == null) {
                        if (groups.size() >= MAX_RELATIONS) {
                            limited = true;
                            break outer;
                        }
                        group = new Group(relation);
                        groups.put(key, group);
                    }
                    group.ancestors.add(entry.getKey());
                    if (group.paths.size() < explanations) {
                        List<Long> edges = new ArrayList<>();
                        pa.edges().forEach(e -> edges.add(e.id()));
                        for (int i = pb.edges().size() - 1; i >= 0; i--) {
                            edges.add(pb.edges().get(i).id());
                        }
                        group.paths.add(
                                new Path(
                                        entry.getKey(),
                                        pa.members(),
                                        pb.members(),
                                        edges,
                                        "NOT_APPLICABLE"));
                    } else {
                        group.truncated = true;
                    }
                }
            }
        }
        List<Relation> result = new ArrayList<>();
        for (var group : groups.values()) {
            result.add(
                    group.relation.toBuilder()
                            .commonAncestorIds(new ArrayList<>(group.ancestors))
                            .paths(group.paths)
                            .explanationsTruncated(group.truncated)
                            .build());
        }
        boolean conflict = false;
        if (includeBloodAssertions) {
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
                boolean sibling = edge.type() == RelationshipType.SIBLING_ASSERTION;
                boolean compatible =
                        result.isEmpty()
                                || result.stream()
                                        .anyMatch(
                                                r ->
                                                        sibling
                                                                ? r.fromUp() != null
                                                                        && r.fromUp() == 1
                                                                        && r.toUp() == 1
                                                                : forward
                                                                        ? r.fromUp() != null
                                                                                && r.fromUp() == 0
                                                                                && (edge
                                                                                                        .assertedGenerations()
                                                                                                == null
                                                                                        || edge.assertedGenerations()
                                                                                                .equals(
                                                                                                        r
                                                                                                                .toUp()))
                                                                        : r.toUp() != null
                                                                                && r.toUp() == 0
                                                                                && (edge
                                                                                                        .assertedGenerations()
                                                                                                == null
                                                                                        || edge.assertedGenerations()
                                                                                                .equals(
                                                                                                        r
                                                                                                                .fromUp())));
                conflict |= !compatible;
                String ancestor =
                        edge.assertedGenerations() == null
                                ? "tổ tiên được ghi nhận"
                                : "tổ tiên cách "
                                        + edge.assertedGenerations()
                                        + " thế hệ (theo nguồn)";
                result.add(
                        Relation.builder()
                                .type(
                                        sibling
                                                ? "ASSERTED_SIBLINGS"
                                                : forward
                                                        ? "ASSERTED_ANCESTOR"
                                                        : "ASSERTED_DESCENDANT")
                                .basis("ASSERTION")
                                .fromCallsTo(
                                        sibling
                                                ? "anh/chị/em được ghi nhận"
                                                : forward ? "hậu duệ được ghi nhận" : ancestor)
                                .toCallsFrom(
                                        sibling
                                                ? "anh/chị/em được ghi nhận"
                                                : forward ? ancestor : "hậu duệ được ghi nhận")
                                .fromUp(sibling ? null : forward ? 0 : edge.assertedGenerations())
                                .toUp(sibling ? null : forward ? edge.assertedGenerations() : 0)
                                .paths(
                                        List.of(
                                                new Path(
                                                        null,
                                                        List.of(from),
                                                        List.of(to),
                                                        List.of(edge.id()),
                                                        "NOT_APPLICABLE")))
                                .missingFacts(List.of("ASSERTION_WITHOUT_PARENT_PATH"))
                                .temporalState("NOT_APPLICABLE")
                                .build());
            }
        }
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
        return new Analysis(result, limited, conflict);
    }

    private Traversal ancestors(
            Long start, Map<Long, List<FamilyGraphSnapshot.Edge>> parents, int depth) {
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

    private Relation describe(
            FamilyGraphSnapshot graph,
            AncestorPath a,
            AncestorPath b,
            Map<Long, List<FamilyGraphSnapshot.Edge>> parents) {
        int upA = a.steps(), upB = b.steps();
        Set<ParentageKind> kinds = EnumSet.noneOf(ParentageKind.class);
        a.edges()
                .forEach(
                        e -> {
                            if (e.kind() != null) {
                                kinds.add(e.kind());
                            }
                        });
        b.edges()
                .forEach(
                        e -> {
                            if (e.kind() != null) {
                                kinds.add(e.kind());
                            }
                        });
        String basis = kinds.stream().map(Enum::name).sorted().collect(Collectors.joining("+"));
        List<String> missing = new ArrayList<>();
        String type, labelA, labelB;
        Integer degree = null, removed = null;
        if (upA == 0 || upB == 0) {
            boolean aAncestor = upA == 0;
            AncestorPath descendant = aAncestor ? b : a;
            int distance = descendant.steps();
            String elder = ancestorLabel(descendant),
                    younger =
                            distance == 1
                                    ? childWord(descendant.edges().get(0))
                                    : distance == 2
                                            ? "cháu"
                                            : "hậu duệ cách " + distance + " thế hệ";
            type =
                    aAncestor
                            ? distance == 1 ? "PARENT" : "ANCESTOR"
                            : distance == 1 ? "CHILD" : "DESCENDANT";
            labelA = aAncestor ? younger : elder;
            labelB = aAncestor ? elder : younger;
        } else if (upA == 1 && upB == 1) {
            type =
                    basis.equals("BIOLOGICAL")
                            ? siblingType(a.members().get(0), b.members().get(0), parents)
                            : "FAMILY_SIBLINGS";
            labelA =
                    labelB =
                            switch (type) {
                                case "FULL_SIBLINGS" -> "anh/chị/em ruột";
                                case "HALF_SIBLINGS" -> "anh/chị/em cùng một cha hoặc mẹ";
                                case "FAMILY_SIBLINGS" -> "anh/chị/em trong gia đình";
                                default -> "người cùng cha/mẹ được ghi nhận";
                            };
            if (type.equals("SHARED_PARENT")) {
                missing.add("OTHER_PARENT_NOT_AVAILABLE");
            }
            missing.add("SIBLING_ORDER_UNAVAILABLE");
        } else if (upA == 1 || upB == 1) {
            boolean aElder = upA == 1;
            AncestorPath descendant = aElder ? b : a;
            String elder =
                    descendant.steps() == 2
                            ? "anh/chị/em của " + parentWord(descendant.edges().get(0))
                            : "anh/chị/em của tổ tiên cách " + (descendant.steps() - 1) + " thế hệ";
            String younger =
                    descendant.steps() == 2
                            ? "cháu"
                            : "hậu duệ thuộc hàng cháu, lệch " + Math.abs(upA - upB) + " thế hệ";
            type = aElder ? "UNCLE_AUNT" : "NEPHEW_NIECE";
            labelA = aElder ? younger : elder;
            labelB = aElder ? elder : younger;
            removed = Math.abs(upA - upB);
            missing.add("PARENT_SIBLING_ORDER_UNAVAILABLE");
        } else {
            type = "COUSINS";
            degree = Math.min(upA, upB) - 1;
            removed = Math.abs(upA - upB);
            labelA =
                    labelB = removed == 0 ? "anh/chị/em họ" : "họ hàng lệch " + removed + " thế hệ";
            missing.add("COUSIN_ORDER_POLICY_REQUIRED");
        }
        return Relation.builder()
                .type(type)
                .basis(basis)
                .fromCallsTo(labelA)
                .toCallsFrom(labelB)
                .fromUp(upA)
                .toUp(upB)
                .cousinDegree(degree)
                .removed(removed)
                .fromSide(side(a))
                .toSide(side(b))
                .missingFacts(missing)
                .temporalState("NOT_APPLICABLE")
                .build();
    }

    private String siblingType(Long a, Long b, Map<Long, List<FamilyGraphSnapshot.Edge>> parents) {
        Map<ParentRole, Long> pa = knownBiologicalParents(a, parents),
                pb = knownBiologicalParents(b, parents);
        if (pa.size() == 2 && pb.size() == 2) {
            if (pa.equals(pb)) {
                return "FULL_SIBLINGS";
            }
            if (Objects.equals(pa.get(ParentRole.FATHER), pb.get(ParentRole.FATHER))
                    ^ Objects.equals(pa.get(ParentRole.MOTHER), pb.get(ParentRole.MOTHER))) {
                return "HALF_SIBLINGS";
            }
        }
        return "SHARED_PARENT";
    }

    private Map<ParentRole, Long> knownBiologicalParents(
            Long child, Map<Long, List<FamilyGraphSnapshot.Edge>> parents) {
        Map<ParentRole, Long> roles = new EnumMap<>(ParentRole.class);
        var sources =
                parents.getOrDefault(child, List.of()).stream()
                        .filter(e -> e.kind() == ParentageKind.BIOLOGICAL)
                        .toList();
        if (sources.size() != 2) {
            return roles;
        }
        for (var edge : sources) {
            if (edge.role() == ParentRole.FATHER || edge.role() == ParentRole.MOTHER) {
                roles.put(edge.role(), edge.fromMemberId());
            }
        }
        return roles;
    }

    private String ancestorLabel(AncestorPath descendant) {
        int n = descendant.steps();
        var last = descendant.edges().get(n - 1);
        if (n == 1) {
            return parentWord(last);
        }
        if (n == 2) {
            String role =
                    last.role() == ParentRole.FATHER
                            ? "ông"
                            : last.role() == ParentRole.MOTHER ? "bà" : "ông/bà";
            String side = side(descendant);
            return role
                    + (side.equals("PATERNAL") ? " nội" : side.equals("MATERNAL") ? " ngoại" : "");
        }
        return "tổ tiên cách " + n + " thế hệ";
    }

    public String parentWord(FamilyGraphSnapshot.Edge e) {
        return (e.role() == ParentRole.FATHER
                        ? "cha"
                        : e.role() == ParentRole.MOTHER ? "mẹ" : "cha/mẹ")
                + (e.kind() == ParentageKind.ADOPTIVE
                        ? " nuôi"
                        : e.kind() == ParentageKind.LEGAL ? " pháp lý (được ghi nhận)" : "");
    }

    public String childWord(FamilyGraphSnapshot.Edge e) {
        return "con"
                + (e.kind() == ParentageKind.ADOPTIVE
                        ? " nuôi"
                        : e.kind() == ParentageKind.LEGAL
                                ? " theo quan hệ pháp lý được ghi nhận"
                                : "");
    }

    private String side(AncestorPath p) {
        return p.steps() == 0
                ? "NONE"
                : p.edges().get(0).role() == ParentRole.FATHER
                        ? "PATERNAL"
                        : p.edges().get(0).role() == ParentRole.MOTHER ? "MATERNAL" : "UNSPECIFIED";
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

    public record Analysis(
            List<Relation> relations, boolean limited, boolean conflictingAssertion) {
        public Analysis {
            relations = List.copyOf(relations);
        }
    }

    private record AncestorPath(List<Long> members, List<FamilyGraphSnapshot.Edge> edges) {
        int steps() {
            return edges.size();
        }

        Long ancestor() {
            return members.get(members.size() - 1);
        }

        Long branch() {
            return steps() == 0 ? members.get(0) : members.get(members.size() - 2);
        }

        AncestorPath append(FamilyGraphSnapshot.Edge edge) {
            var ids = new ArrayList<>(members);
            ids.add(edge.fromMemberId());
            var links = new ArrayList<>(edges);
            links.add(edge);
            return new AncestorPath(List.copyOf(ids), List.copyOf(links));
        }
    }

    private record Traversal(Map<Long, List<AncestorPath>> paths, boolean limited) {}

    private static class Group {
        final Set<Long> ancestors = new LinkedHashSet<>();
        final List<Path> paths = new ArrayList<>();
        Relation relation;
        boolean truncated;

        Group(Relation relation) {
            this.relation = relation;
        }
    }
}
