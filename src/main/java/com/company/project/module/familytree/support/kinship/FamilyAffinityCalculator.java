package com.company.project.module.familytree.support.kinship;

import static com.company.project.module.familytree.support.kinship.KinshipWords.childWord;
import static com.company.project.module.familytree.support.kinship.KinshipWords.parentWord;
import static com.company.project.module.familytree.support.kinship.RelationshipTemporalEvaluator.eligible;
import static com.company.project.module.familytree.support.kinship.RelationshipTemporalEvaluator.pathState;

import com.company.project.module.familytree.dto.response.KinshipResponse.Path;
import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.enums.TemporalState;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Node;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.model.KinshipAnalysis;

import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Enumerates supplied family facts along paths that include at least one partnership. */
final class FamilyAffinityCalculator {
    private static final int MAX_STATES = 5_000;
    private static final int MAX_RELATIONS = 20;
    private final KinshipOrderResolver order = new KinshipOrderResolver();

    KinshipAnalysis calculate(
            FamilyGraphSnapshot graph, Long from, Long to, LocalDate asOf,
            int depth, int maxPaths, Map<Long, TemporalState> states, int existingRelationCount) {
        boolean limited = false;
        Map<Long, List<Edge>> adjacency = buildAdjacency(graph, states, asOf);
        ArrayDeque<Walk> queue = new ArrayDeque<>();
        queue.add(new Walk(List.of(from), List.of()));
        int produced = 1;
        Map<AffinityKey, Relation> affinity = new LinkedHashMap<>();
        while (!queue.isEmpty()) {
            Walk path = queue.remove();
            if (path.last().equals(to)) {
                if (path.edges().size() > 1
                        && path.edges().stream().anyMatch(Edge::isPartnership)) {
                    List<Long> edgeIds = path.edges().stream().map(Edge::id).toList();
                    TemporalState state = pathState(edgeIds, states);
                    DirectionalLabels labels = affinityLabels(path, graph);
                    AffinityKey key = new AffinityKey(path.members(), state);
                    Path explanation =
                            new Path(
                                    null,
                                    path.members(),
                                    List.of(to),
                                    edgeIds,
                                    state.name());
                    Relation previous = affinity.get(key);
                    if (previous == null) {
                        if (affinity.size() + existingRelationCount >= MAX_RELATIONS) {
                            limited = true;
                            break;
                        }
                        affinity.put(key, newRelation(labels, state, explanation));
                    } else {
                        affinity.put(key, appendExplanation(previous, explanation, maxPaths));
                    }
                }
                continue;
            }
            for (var edge : adjacency.getOrDefault(path.last(), List.of())) {
                Long next =
                        edge.fromMemberId().equals(path.last())
                                ? edge.toMemberId()
                                : edge.fromMemberId();
                if (path.members().contains(next)) {
                    continue;
                }
                if (path.edges().size() >= depth) {
                    limited = true;
                    continue;
                }
                if (produced >= MAX_STATES) {
                    limited = true;
                    break;
                }
                produced++;
                queue.add(path.append(next, edge));
            }
        }
        return new KinshipAnalysis(new ArrayList<>(affinity.values()), limited, false);
    }

    private Map<Long, List<Edge>> buildAdjacency(
            FamilyGraphSnapshot graph, Map<Long, TemporalState> states, LocalDate asOf) {
        Map<Long, List<Edge>> adjacency = new HashMap<>();
        for (var edge : graph.edges()) {
            if ((edge.isParent() || edge.isPartnership())
                    && eligible(edge, states.get(edge.id()), asOf)) {
                adjacency.computeIfAbsent(edge.fromMemberId(), k -> new ArrayList<>()).add(edge);
                adjacency.computeIfAbsent(edge.toMemberId(), k -> new ArrayList<>()).add(edge);
            }
        }
        return adjacency;
    }

    private Relation newRelation(DirectionalLabels labels, TemporalState state, Path explanation) {
        String suffix = state == TemporalState.HISTORICAL ? " (quan hệ lịch sử)" : "";
        return Relation.builder().type("AFFINITY").basis("FAMILY_PATH")
                .fromCallsTo(labels.fromCallsTo() + suffix)
                .toCallsFrom(labels.toCallsFrom() + suffix)
                .fromToDescription(labels.fromDescription() + suffix)
                .toFromDescription(labels.toDescription() + suffix)
                .temporalState(state.name()).paths(List.of(explanation)).build();
    }

    private Relation appendExplanation(Relation relation, Path explanation, int maxPaths) {
        if (relation.paths().size() >= maxPaths) {
            return relation.toBuilder().explanationsTruncated(true).build();
        }
        var paths = new ArrayList<>(relation.paths());
        paths.add(explanation);
        return relation.toBuilder().paths(paths).build();
    }

    private DirectionalLabels affinityLabels(Walk path, FamilyGraphSnapshot graph) {
        List<Direction> directions = new ArrayList<>();
        for (int i = 0; i < path.edges().size(); i++) {
            Edge edge = path.edges().get(i);
            directions.add(
                    edge.isPartnership()
                            ? Direction.TO_PARTNER
                            : edge.fromMemberId().equals(path.members().get(i))
                                    ? Direction.TO_CHILD : Direction.TO_PARENT);
        }
        if (directions.equals(List.of(Direction.TO_CHILD, Direction.TO_PARTNER))) {
            Node child = graph.nodes().get(path.members().get(1));
            return new DirectionalLabels(
                    inlawChild(graph.nodes().get(path.last())), inlawParent(path.edges().get(0), child));
        }
        if (directions.equals(List.of(Direction.TO_PARTNER, Direction.TO_PARENT))) {
            Node spouse = graph.nodes().get(path.members().get(1));
            return new DirectionalLabels(
                    inlawParent(path.edges().get(1), spouse), inlawChild(graph.nodes().get(path.members().get(0))));
        }
        if (directions.equals(List.of(Direction.TO_PARENT, Direction.TO_PARTNER))) {
            return new DirectionalLabels(partner(path, graph, 1, 2) + " của " + parentWord(path.edges().get(0)),
                    "con của " + partner(path, graph, 1, 1));
        }
        if (directions.equals(List.of(Direction.TO_PARTNER, Direction.TO_CHILD))) {
            return new DirectionalLabels("con của " + partner(path, graph, 0, 1),
                    partner(path, graph, 0, 0) + " của " + parentWord(path.edges().get(1)));
        }
        if (directions.equals(List.of(Direction.TO_PARENT, Direction.TO_CHILD, Direction.TO_PARTNER))) {
            String forward = partner(path, graph, 2, 3) + " của " + sibling(path, graph, 0, 2, 1);
            String reverse = sibling(path, graph, 2, 0, 1) + " của " + partner(path, graph, 2, 2);
            return new DirectionalLabels(siblingSpouse(path, graph, 0, 2, 1, 3, 2, forward),
                    spouseSibling(path, graph, 2, 0, 1, 2, reverse), forward, reverse);
        }
        if (directions.equals(List.of(Direction.TO_PARTNER, Direction.TO_PARENT, Direction.TO_CHILD))) {
            String forward = sibling(path, graph, 1, 3, 2) + " của " + partner(path, graph, 0, 1);
            String reverse = partner(path, graph, 0, 0) + " của " + sibling(path, graph, 3, 1, 2);
            return new DirectionalLabels(spouseSibling(path, graph, 1, 3, 2, 0, forward),
                    siblingSpouse(path, graph, 3, 1, 2, 0, 0, reverse), forward, reverse);
        }
        if (directions.equals(List.of(Direction.TO_CHILD, Direction.TO_CHILD, Direction.TO_PARTNER))
                && biological(path, 0, 1)) {
            String forward = grandchildInLaw(path, graph, 2, 3);
            String reverse = grandparent(path.edges().get(0), path.edges().get(1)) + " của " + partner(path, graph, 2, 2);
            return new DirectionalLabels(customGrandchild(path, graph, 2, 3, forward), reverse, forward, reverse);
        }
        if (directions.equals(List.of(Direction.TO_PARTNER, Direction.TO_PARENT, Direction.TO_PARENT))
                && biological(path, 1, 2)) {
            String forward = grandparent(path.edges().get(2), path.edges().get(1)) + " của " + partner(path, graph, 0, 1);
            String reverse = grandchildInLaw(path, graph, 0, 0);
            return new DirectionalLabels(forward, customGrandchild(path, graph, 0, 0, reverse), forward, reverse);
        }
        String fromCallsTo = "";
        String toCallsFrom = "";
        for (int i = 0; i < path.edges().size(); i++) {
            Edge edge = path.edges().get(i);
            String term =
                    edge.isPartnership()
                            ? partner(path, graph, i, i + 1)
                            : directions.get(i) == Direction.TO_PARENT
                                    ? parentWord(edge)
                                    : childWord(edge);
            fromCallsTo = term + (fromCallsTo.isEmpty() ? "" : " của " + fromCallsTo);
        }
        for (int i = path.edges().size() - 1; i >= 0; i--) {
            Edge edge = path.edges().get(i);
            String term =
                    edge.isPartnership()
                            ? partner(path, graph, i, i)
                            : directions.get(i) == Direction.TO_CHILD
                                    ? parentWord(edge)
                                    : childWord(edge);
            toCallsFrom = term + (toCallsFrom.isEmpty() ? "" : " của " + toCallsFrom);
        }
        return new DirectionalLabels(fromCallsTo, toCallsFrom);
    }

    private String inlawChild(Node person) {
        return person.gender() == Gender.FEMALE
                ? "con dâu"
                : person.gender() == Gender.MALE ? "con rể" : "phối ngẫu của con";
    }

    private String partner(Walk path, FamilyGraphSnapshot graph, int edgeIndex, int personIndex) {
        if (path.edges().get(edgeIndex).type() == RelationshipType.PARTNER) {
            return "bạn đời";
        }
        Gender gender = graph.nodes().get(path.members().get(personIndex)).gender();
        return gender == Gender.FEMALE ? "vợ" : gender == Gender.MALE ? "chồng" : "phối ngẫu (chưa rõ giới tính)";
    }

    private String sibling(Walk path, FamilyGraphSnapshot graph, int self, int target, int parent) {
        var relativeOrder = order.resolve(graph, path.members().get(parent), path.members().get(target), path.members().get(self));
        if (relativeOrder == RelativeOrder.UNKNOWN || relativeOrder == RelativeOrder.CONFLICT) {
            String reason = relativeOrder == RelativeOrder.CONFLICT ? "thứ bậc mâu thuẫn" : "chưa rõ thứ bậc";
            return "người cùng " + parentWord(path.edges().get(Math.min(parent, target))) + " (" + reason + ")";
        }
        return KinshipAddressFormatter.peerWord(graph.nodes().get(path.members().get(target)).gender(), relativeOrder);
    }

    private boolean biological(Walk path, int first, int second) {
        return path.edges().get(first).kind() == ParentageKind.BIOLOGICAL
                && path.edges().get(second).kind() == ParentageKind.BIOLOGICAL;
    }

    private String grandchildInLaw(Walk path, FamilyGraphSnapshot graph, int edge, int person) {
        String spouse = partner(path, graph, edge, person);
        return "vợ".equals(spouse) ? "cháu dâu" : "chồng".equals(spouse) ? "cháu rể" : spouse + " của cháu";
    }

    private String grandparent(Edge elder, Edge younger) {
        if (elder.role() == ParentRole.UNSPECIFIED || younger.role() == ParentRole.UNSPECIFIED
                || elder.role() == null || younger.role() == null) {
            return parentWord(elder) + " của " + parentWord(younger);
        }
        return (elder.role() == ParentRole.FATHER ? "ông" : "bà")
                + (younger.role() == ParentRole.FATHER ? " nội" : " ngoại");
    }

    private String inlawParent(Edge parent, Node spouse) {
        return parentWord(parent)
                + " của "
                + (spouse.gender() == Gender.FEMALE
                        ? "vợ"
                        : spouse.gender() == Gender.MALE ? "chồng" : "phối ngẫu");
    }

    private String siblingSpouse(Walk path, FamilyGraphSnapshot graph, int self, int sibling, int parent,
            int spouse, int partnership, String fallback) {
        if (path.edges().get(partnership).type() != RelationshipType.SPOUSE) return fallback;
        Gender siblingGender = graph.nodes().get(path.members().get(sibling)).gender();
        Gender spouseGender = graph.nodes().get(path.members().get(spouse)).gender();
        if (!(siblingGender == Gender.MALE && spouseGender == Gender.FEMALE
                || siblingGender == Gender.FEMALE && spouseGender == Gender.MALE)) return fallback;
        RelativeOrder position = order.resolve(graph, path.members().get(parent), path.members().get(sibling), path.members().get(self));
        KinshipTerm term = KinshipCustomTerms.peerTerm(siblingGender, position, "");
        return term == null ? fallback : KinshipCustomTerms.word(graph,
                KinshipTerm.valueOf(term.name() + (spouseGender == Gender.FEMALE ? "_WIFE" : "_HUSBAND")), fallback);
    }

    private String spouseSibling(Walk path, FamilyGraphSnapshot graph, int spouse, int sibling, int parent,
            int partnership, String fallback) {
        if (path.edges().get(partnership).type() != RelationshipType.SPOUSE) return fallback;
        Gender spouseGender = graph.nodes().get(path.members().get(spouse)).gender();
        if (spouseGender != Gender.MALE && spouseGender != Gender.FEMALE) return fallback;
        RelativeOrder position = order.resolve(graph, path.members().get(parent), path.members().get(sibling), path.members().get(spouse));
        return KinshipCustomTerms.word(graph, KinshipCustomTerms.peerTerm(
                graph.nodes().get(path.members().get(sibling)).gender(), position,
                spouseGender == Gender.MALE ? "HUSBAND_" : "WIFE_"), fallback);
    }

    private String customGrandchild(Walk path, FamilyGraphSnapshot graph, int partnership, int person, String fallback) {
        return path.edges().get(partnership).type() != RelationshipType.SPOUSE ? fallback
                : KinshipCustomTerms.childInLaw(graph, graph.nodes().get(path.members().get(person)).gender(), true, fallback);
    }

    private enum Direction { TO_PARENT, TO_CHILD, TO_PARTNER }

    private record DirectionalLabels(String fromCallsTo, String toCallsFrom, String fromDescription, String toDescription) {
        DirectionalLabels(String fromCallsTo, String toCallsFrom) {
            this(fromCallsTo, toCallsFrom, fromCallsTo, toCallsFrom);
        }
    }

    private record AffinityKey(List<Long> memberIds, TemporalState temporalState) {
        private AffinityKey {
            memberIds = List.copyOf(memberIds);
        }
    }

    private record Walk(List<Long> members, List<Edge> edges) {
        Long last() {
            return members.get(members.size() - 1);
        }

        Walk append(Long next, Edge edge) {
            var ids = new ArrayList<>(members);
            ids.add(next);
            var links = new ArrayList<>(edges);
            links.add(edge);
            return new Walk(List.copyOf(ids), List.copyOf(links));
        }
    }
}
