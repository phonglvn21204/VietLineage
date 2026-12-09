package com.company.project.module.familytree.support;

import com.company.project.module.familytree.dto.response.BranchGraphResponse;
import com.company.project.module.familytree.dto.response.FamilyGraphResponse;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.mapper.FamilyGraphMapper;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Projects only authorized facts; spouse edges never become routes into another family. */
@Component
@RequiredArgsConstructor
public class BranchGraphProjector {
    private final FamilyGraphMapper mapper;

    public BranchGraphResponse project(FamilyGraphSnapshot source, List<FamilyBranch> branches,
            FamilyBranch expanded, Long focus, int depth, int maxNodes, int maxEdges) {
        Map<Long, FamilyBranch> markers = new LinkedHashMap<>();
        for (FamilyBranch branch : branches) {
            if (branch.getStatus() == BranchStatus.ACTIVE && branch.getRootMember() != null
                    && source.nodes().containsKey(branch.getRootMember().getId())) {
                markers.put(branch.getRootMember().getId(), branch);
            }
        }
        Map<Long, List<Long>> children = new HashMap<>();
        Set<Long> hasParent = new HashSet<>();
        for (var edge : source.edges()) {
            if (edge.isParent()) {
                children.computeIfAbsent(edge.fromMemberId(), key -> new ArrayList<>()).add(edge.toMemberId());
                hasParent.add(edge.toMemberId());
            }
        }
        List<Long> roots = focus == null ? source.nodes().keySet().stream()
                .filter(id -> !hasParent.contains(id)).toList() : List.of(focus);
        record Step(Long id, int depth) {}
        ArrayDeque<Step> queue = new ArrayDeque<>();
        Set<Long> selected = new LinkedHashSet<>();
        boolean limited = source.limitReached(), hasMore = false;
        for (Long id : roots) {
            if (selected.size() >= maxNodes) {
                limited = true;
                hasMore = true;
                break;
            }
            selected.add(id);
            queue.add(new Step(id, 0));
        }
        while (!queue.isEmpty()) {
            Step step = queue.remove();
            FamilyBranch marker = markers.get(step.id());
            boolean collapsed = marker != null && (expanded == null || !marker.getId().equals(expanded.getId()));
            for (Long child : children.getOrDefault(step.id(), List.of())) {
                if (selected.contains(child)) {
                    continue;
                }
                if (collapsed || step.depth() >= depth) {
                    hasMore = true;
                } else if (selected.size() >= maxNodes) {
                    limited = true;
                    hasMore = true;
                } else {
                    selected.add(child);
                    queue.add(new Step(child, step.depth() + 1));
                }
            }
        }
        // Partners are context for the selected lineage, never additional traversal seeds.
        Set<Long> lineage = Set.copyOf(selected);
        for (var edge : source.edges()) {
            if (!edge.isPartnership()) {
                continue;
            }
            Long partner = lineage.contains(edge.fromMemberId()) ? edge.toMemberId()
                    : lineage.contains(edge.toMemberId()) ? edge.fromMemberId() : null;
            if (partner != null && !selected.contains(partner)) {
                if (selected.size() >= maxNodes) {
                    limited = true;
                    hasMore = true;
                } else {
                    selected.add(partner);
                }
            }
        }
        var edges = source.edges().stream().filter(e -> selected.contains(e.fromMemberId())
                && selected.contains(e.toMemberId())).toList();
        limited |= edges.size() > maxEdges;
        List<BranchGraphResponse.Marker> result = new ArrayList<>();
        for (var entry : markers.entrySet()) {
            if (!selected.contains(entry.getKey())) {
                continue;
            }
            FamilyBranch branch = entry.getValue();
            FamilyBranch parent = branch.getParentBranch();
            Long parentId = parent != null && parent.getRootMember() != null
                    && markers.containsKey(parent.getRootMember().getId()) ? parent.getId() : null;
            boolean collapsed = expanded == null || !branch.getId().equals(expanded.getId());
            boolean expandable = children.getOrDefault(entry.getKey(), List.of()).stream()
                    .anyMatch(id -> !selected.contains(id));
            result.add(new BranchGraphResponse.Marker(branch.getId(), branch.getVersion(), branch.getName(),
                    entry.getKey(), parentId, collapsed, expandable));
        }
        var graph = new FamilyGraphResponse(source.treeId(), source.version(), focus, GraphDirection.DESCENDANTS,
                depth, selected.stream().map(source.nodes()::get).map(mapper::toNode).toList(),
                edges.stream().limit(maxEdges).map(mapper::toEdge).toList(), limited, hasMore || limited,
                limited ? "LIMIT_REACHED" : "SCOPE_COMPLETE");
        return new BranchGraphResponse(expanded == null ? null : expanded.getId(),
                expanded == null ? null : expanded.getVersion(), graph, List.copyOf(result));
    }
}
