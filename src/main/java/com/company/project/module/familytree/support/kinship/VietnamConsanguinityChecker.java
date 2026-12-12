package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Biological evidence for Article 3(17-18) and Article 5(2)(d), Vietnam Marriage and Family Law. */
@Component
public class VietnamConsanguinityChecker {
    private static final int MAX_DEPTH = 40;
    private static final int MAX_VISITED = 10_000;

    public Result assess(List<Edge> edges, Long from, Long to, boolean sourceLimited) {
        return assess(edges, Map.of(), from, to, sourceLimited);
    }

    public Result assessRelationships(List<FamilyRelationship> relationships, Long from, Long to) {
        Map<Long, Gender> genders = new HashMap<>();
        for (var relationship : relationships) {
            genders.put(relationship.getFromMember().getId(), relationship.getFromMember().getGender());
            genders.put(relationship.getToMember().getId(), relationship.getToMember().getGender());
        }
        return assess(relationships.stream().map(Edge::from).toList(), genders, from, to, false);
    }

    public Result assess(List<Edge> edges, Map<Long, Gender> genders, Long from, Long to, boolean sourceLimited) {
        Map<Long, List<Long>> parents = new HashMap<>();
        for (Edge edge : edges) {
            if (edge.isParent() && edge.kind() == ParentageKind.BIOLOGICAL) {
                parents.computeIfAbsent(edge.toMemberId(), key -> new ArrayList<>()).add(edge.fromMemberId());
            }
        }
        Traversal left = ancestors(from, parents);
        Traversal right = ancestors(to, parents);
        if (left.paths().containsKey(to)) {
            return new Result("PROHIBITED_DIRECT_BLOOD", to, left.paths().get(to), List.of(to), false);
        }
        if (right.paths().containsKey(from)) {
            return new Result("PROHIBITED_DIRECT_BLOOD", from, List.of(from), right.paths().get(from), false);
        }
        for (var entry : left.paths().entrySet()) {
            List<Long> other = right.paths().get(entry.getKey());
            if (other != null && entry.getValue().size() <= 3 && other.size() <= 3) {
                return new Result("PROHIBITED_THREE_GENERATIONS", entry.getKey(), entry.getValue(), other, false);
            }
        }
        for (Edge edge : edges) {
            if (edge.isParent() && pair(edge, from, to) && edge.kind() == ParentageKind.ADOPTIVE) {
                return evidence("PROHIBITED_ADOPTIVE_PARENT", from, to);
            }
        }
        Result affinity = affinity(edges, genders, from, to);
        if (affinity != null && affinity.prohibited()) {
            return affinity;
        }
        for (Edge edge : edges) {
            if ((edge.type() == RelationshipType.SIBLING_ASSERTION
                    || edge.type() == RelationshipType.ANCESTOR_ASSERTION)
                    && (edge.kind() == null || edge.kind() == ParentageKind.BIOLOGICAL)
                    && (edge.fromMemberId().equals(from) && edge.toMemberId().equals(to)
                    || edge.fromMemberId().equals(to) && edge.toMemberId().equals(from))) {
                return new Result("REVIEW_REQUIRED_ASSERTION", null,
                        List.of(from), List.of(to), sourceLimited);
            }
        }
        if (affinity != null) {
            return affinity;
        }
        for (Edge edge : edges) {
            if (pair(edge, from, to) && ((edge.isParent() && edge.kind() == ParentageKind.LEGAL)
                    || edge.type() == RelationshipType.ADOPTIVE_PARENT
                    || edge.type() == RelationshipType.ADOPTIVE_CHILD)) {
                return evidence("REVIEW_REQUIRED_PARENTAGE", from, to);
            }
        }
        return new Result("UNDETERMINED", null, List.of(), List.of(),
                sourceLimited || left.limited() || right.limited());
    }

    private Result affinity(List<Edge> edges, Map<Long, Gender> genders, Long from, Long to) {
        // Only the specifically listed in-law/step-parent combinations are concluded automatically.
        Map<Long, List<Edge>> partners = new HashMap<>();
        for (var edge : edges) {
            if (edge.isPartnership()) {
                partners.computeIfAbsent(edge.fromMemberId(), key -> new ArrayList<>()).add(edge);
                partners.computeIfAbsent(edge.toMemberId(), key -> new ArrayList<>()).add(edge);
            }
        }
        Result review = null;
        for (var parent : edges) {
            if (!parent.isParent()) {
                continue;
            }
            Long p = parent.fromMemberId();
            Long child = parent.toMemberId();
            for (var partnership : partners.getOrDefault(child, List.of())) {
                Long inLaw = other(partnership, child);
                if (!pair(p, inLaw, from, to)) {
                    continue;
                }
                Gender pg = genders.get(p), cg = genders.get(child), ig = genders.get(inLaw);
                boolean listed = (pg == Gender.MALE && cg == Gender.MALE && ig == Gender.FEMALE)
                        || (pg == Gender.FEMALE && cg == Gender.FEMALE && ig == Gender.MALE);
                if (listed && partnership.type() == RelationshipType.SPOUSE
                        && parent.kind() != ParentageKind.LEGAL && parent.kind() != null) {
                    return evidence("PROHIBITED_IN_LAW", from, to);
                }
                if (!known(pg) || !known(cg) || !known(ig) || listed) {
                    review = evidence("REVIEW_REQUIRED_AFFINITY", from, to);
                }
            }
            for (var partnership : partners.getOrDefault(p, List.of())) {
                Long step = other(partnership, p);
                if (!pair(step, child, from, to)) {
                    continue;
                }
                Gender pg = genders.get(p), sg = genders.get(step);
                boolean listed = (pg == Gender.FEMALE && sg == Gender.MALE)
                        || (pg == Gender.MALE && sg == Gender.FEMALE);
                if (listed && partnership.type() == RelationshipType.SPOUSE
                        && parent.kind() != ParentageKind.LEGAL && parent.kind() != null) {
                    return evidence("PROHIBITED_STEP_PARENT", from, to);
                }
                if (!known(pg) || !known(sg) || listed) {
                    review = evidence("REVIEW_REQUIRED_AFFINITY", from, to);
                }
            }
        }
        return review;
    }

    private Long other(Edge edge, Long member) {
        return edge.fromMemberId().equals(member) ? edge.toMemberId() : edge.fromMemberId();
    }

    private boolean known(Gender gender) {
        return gender == Gender.MALE || gender == Gender.FEMALE;
    }

    private boolean pair(Edge edge, Long from, Long to) {
        return pair(edge.fromMemberId(), edge.toMemberId(), from, to);
    }

    private boolean pair(Long a, Long b, Long from, Long to) {
        return a.equals(from) && b.equals(to) || a.equals(to) && b.equals(from);
    }

    private Result evidence(String status, Long from, Long to) {
        return new Result(status, null, List.of(from), List.of(to), false);
    }

    private Traversal ancestors(Long memberId, Map<Long, List<Long>> parents) {
        Map<Long, List<Long>> paths = new LinkedHashMap<>();
        ArrayDeque<List<Long>> queue = new ArrayDeque<>();
        queue.add(List.of(memberId));
        boolean limited = false;
        while (!queue.isEmpty()) {
            List<Long> path = queue.remove();
            Long current = path.get(path.size() - 1);
            if (paths.containsKey(current)) {
                continue;
            }
            if (paths.size() >= MAX_VISITED) {
                limited = true;
                break;
            }
            paths.put(current, path);
            if (path.size() > MAX_DEPTH) {
                limited = true;
                continue;
            }
            for (Long parent : parents.getOrDefault(current, List.of())) {
                if (!path.contains(parent)) {
                    List<Long> next = new ArrayList<>(path);
                    next.add(parent);
                    queue.add(next);
                }
            }
        }
        return new Traversal(paths, limited);
    }

    private record Traversal(Map<Long, List<Long>> paths, boolean limited) {}

    public record Result(String status, Long commonAncestorId, List<Long> fromPath,
            List<Long> toPath, boolean limitReached) {
        public boolean prohibited() {
            return status.startsWith("PROHIBITED_");
        }

        public boolean requiresReview() {
            return status.startsWith("REVIEW_REQUIRED_");
        }
    }
}
