package com.company.project.module.familytree.support;

import com.company.project.module.familytree.dto.response.KinshipResponse.Path;
import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.enums.TemporalState;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Node;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class FamilyKinshipCalculator {
    private static final int MAX_STATES = 5_000, MAX_RELATIONS = 20;
    private final BloodKinshipCalculator blood;
    private final RelationshipTemporalEvaluator temporal;

    public BloodKinshipCalculator.Analysis calculate(
            FamilyGraphSnapshot graph,
            Long from,
            Long to,
            LocalDate asOf,
            int depth,
            int maxPaths) {
        if (from.equals(to)) {
            return new BloodKinshipCalculator.Analysis(List.of(), false, false);
        }
        Map<Long, Edge> byId = new HashMap<>();
        Map<Long, TemporalState> states = new HashMap<>();
        for (var edge : graph.edges()) {
            byId.put(edge.id(), edge);
            states.put(
                    edge.id(),
                    temporal.evaluate(
                            edge,
                            asOf,
                            graph.nodes().get(edge.fromMemberId()),
                            graph.nodes().get(edge.toMemberId())));
        }
        var structural =
                blood.calculate(
                        graph,
                        from,
                        to,
                        depth,
                        20,
                        e -> e.isParent() && eligible(e, states.get(e.id()), asOf),
                        false);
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
        for (var edge : graph.edges()) {
            boolean forward = edge.fromMemberId().equals(from) && edge.toMemberId().equals(to),
                    reverse = edge.fromMemberId().equals(to) && edge.toMemberId().equals(from);
            if (!forward && !reverse || !eligible(edge, states.get(edge.id()), asOf)) {
                continue;
            }
            String a, b, type, basis;
            TemporalState state = states.get(edge.id());
            String historical =
                    state == TemporalState.INACTIVE || state == TemporalState.HISTORICAL
                            ? " (quan hệ lịch sử)"
                            : "";
            if (edge.isPartnership()) {
                type = "PARTNERSHIP";
                basis = edge.type().name();
                a = partnerWord(edge, graph.nodes().get(to)) + historical;
                b = partnerWord(edge, graph.nodes().get(from)) + historical;
            } else if (edge.type() == RelationshipType.GUARDIAN
                    || edge.type() == RelationshipType.FOSTER_CARE) {
                type = edge.type().name();
                basis = type;
                String carer = type.equals("GUARDIAN") ? "người giám hộ" : "người nuôi dưỡng";
                String ward =
                        type.equals("GUARDIAN") ? "người được giám hộ" : "người được nuôi dưỡng";
                a = (forward ? ward : carer) + historical;
                b = (forward ? carer : ward) + historical;
            } else if ((edge.type() == RelationshipType.SIBLING_ASSERTION
                            || edge.type() == RelationshipType.ANCESTOR_ASSERTION)
                    && edge.kind() != null
                    && edge.kind() != ParentageKind.BIOLOGICAL) {
                type = edge.type().name();
                basis = "ASSERTION+" + edge.kind();
                a = b = "quan hệ gia đình theo nguồn";
            } else {
                continue;
            }
            result.add(
                    Relation.builder()
                            .type(type)
                            .basis(basis)
                            .fromCallsTo(a)
                            .toCallsFrom(b)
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
        Map<Long, List<Edge>> adjacency = new HashMap<>();
        for (var edge : graph.edges()) {
            if ((edge.isParent() || edge.isPartnership())
                    && eligible(edge, states.get(edge.id()), asOf)) {
                adjacency.computeIfAbsent(edge.fromMemberId(), k -> new ArrayList<>()).add(edge);
                adjacency.computeIfAbsent(edge.toMemberId(), k -> new ArrayList<>()).add(edge);
            }
        }
        ArrayDeque<Walk> queue = new ArrayDeque<>();
        queue.add(new Walk(List.of(from), List.of()));
        int produced = 1;
        Map<String, Relation> affinity = new LinkedHashMap<>();
        while (!queue.isEmpty()) {
            Walk path = queue.remove();
            if (path.last().equals(to)) {
                if (path.edges().size() > 1
                        && path.edges().stream().anyMatch(Edge::isPartnership)) {
                    TemporalState state =
                            pathState(path.edges().stream().map(Edge::id).toList(), states);
                    String[] labels = affinityLabels(path, graph);
                    String suffix = state == TemporalState.HISTORICAL ? " (quan hệ lịch sử)" : "";
                    String key = path.members() + ":" + state;
                    Path explanation =
                            new Path(
                                    null,
                                    path.members(),
                                    List.of(to),
                                    path.edges().stream().map(Edge::id).toList(),
                                    state.name());
                    Relation previous = affinity.get(key);
                    if (previous == null) {
                        if (affinity.size() + result.size() >= MAX_RELATIONS) {
                            limited = true;
                            break;
                        }
                        affinity.put(
                                key,
                                Relation.builder()
                                        .type("AFFINITY")
                                        .basis("FAMILY_PATH")
                                        .fromCallsTo(labels[0] + suffix)
                                        .toCallsFrom(labels[1] + suffix)
                                        .temporalState(state.name())
                                        .paths(List.of(explanation))
                                        .build());
                    } else if (previous.paths().size() < maxPaths) {
                        var paths = new ArrayList<>(previous.paths());
                        paths.add(explanation);
                        affinity.put(key, previous.toBuilder().paths(paths).build());
                    } else {
                        affinity.put(key, previous.toBuilder().explanationsTruncated(true).build());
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
        result.addAll(affinity.values());
        if (result.size() > MAX_RELATIONS) {
            result = new ArrayList<>(result.subList(0, MAX_RELATIONS));
            limited = true;
        }
        return new BloodKinshipCalculator.Analysis(result, limited, false);
    }

    private boolean eligible(Edge edge, TemporalState state, LocalDate requested) {
        if (state != TemporalState.INACTIVE && state != TemporalState.HISTORICAL) {
            return true;
        }
        if (requested != null) {
            return false;
        }
        return edge.validFrom() == null
                || edge.validFrom().earliest() == null
                || !edge.validFrom()
                        .earliest()
                        .isAfter(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")));
    }

    private TemporalState pathState(List<Long> ids, Map<Long, TemporalState> states) {
        boolean possible = false;
        for (Long id : ids) {
            TemporalState state = states.get(id);
            if (state == TemporalState.INACTIVE || state == TemporalState.HISTORICAL) {
                return TemporalState.HISTORICAL;
            }
            possible |= state == TemporalState.POSSIBLY_ACTIVE;
        }
        return possible ? TemporalState.POSSIBLY_ACTIVE : TemporalState.DEFINITELY_ACTIVE;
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

    private String[] affinityLabels(Walk path, FamilyGraphSnapshot graph) {
        List<String> directions = new ArrayList<>();
        for (int i = 0; i < path.edges().size(); i++) {
            var e = path.edges().get(i);
            directions.add(
                    e.isPartnership()
                            ? "SPOUSE"
                            : e.fromMemberId().equals(path.members().get(i)) ? "DOWN" : "UP");
        }
        if (directions.equals(List.of("DOWN", "SPOUSE"))) {
            return new String[] {
                inlawChild(graph.nodes().get(path.last())),
                inlawParent(path.edges().get(0), graph.nodes().get(path.members().get(1)))
            };
        }
        if (directions.equals(List.of("SPOUSE", "UP"))) {
            return new String[] {
                inlawParent(path.edges().get(1), graph.nodes().get(path.members().get(1))),
                inlawChild(graph.nodes().get(path.members().get(0)))
            };
        }
        if (directions.equals(List.of("UP", "SPOUSE"))) {
            return new String[] {
                "phối ngẫu của " + blood.parentWord(path.edges().get(0)), "con của phối ngẫu"
            };
        }
        if (directions.equals(List.of("SPOUSE", "DOWN"))) {
            return new String[] {
                "con của phối ngẫu", "phối ngẫu của " + blood.parentWord(path.edges().get(1))
            };
        }
        if (directions.equals(List.of("UP", "DOWN", "SPOUSE"))) {
            return new String[] {"phối ngẫu của anh/chị/em", "anh/chị/em của phối ngẫu"};
        }
        if (directions.equals(List.of("SPOUSE", "UP", "DOWN"))) {
            return new String[] {"anh/chị/em của phối ngẫu", "phối ngẫu của anh/chị/em"};
        }
        String a = "", b = "";
        for (int i = 0; i < path.edges().size(); i++) {
            Edge edge = path.edges().get(i);
            String term =
                    edge.isPartnership()
                            ? "phối ngẫu"
                            : directions.get(i).equals("UP")
                                    ? blood.parentWord(edge)
                                    : blood.childWord(edge);
            a = term + (a.isEmpty() ? "" : " của " + a);
        }
        for (int i = path.edges().size() - 1; i >= 0; i--) {
            Edge edge = path.edges().get(i);
            String term =
                    edge.isPartnership()
                            ? "phối ngẫu"
                            : directions.get(i).equals("DOWN")
                                    ? blood.parentWord(edge)
                                    : blood.childWord(edge);
            b = term + (b.isEmpty() ? "" : " của " + b);
        }
        return new String[] {a, b};
    }

    private String inlawChild(Node person) {
        return person.gender() == Gender.FEMALE
                ? "con dâu"
                : person.gender() == Gender.MALE ? "con rể" : "phối ngẫu của con";
    }

    private String inlawParent(Edge parent, Node spouse) {
        return blood.parentWord(parent)
                + " của "
                + (spouse.gender() == Gender.FEMALE
                        ? "vợ"
                        : spouse.gender() == Gender.MALE ? "chồng" : "phối ngẫu");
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
