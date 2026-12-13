package com.company.project.module.familytree.support;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.familytree.dto.response.BranchGraphResponse;
import com.company.project.module.familytree.dto.response.FamilyGraphResponse;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.BranchExpansionKind;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.mapper.FamilyGraphMapper;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.repository.BranchGraphRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Runs within the branch service's repeatable-read transaction. Partners are never traversal seeds. */
@Component
@RequiredArgsConstructor
public class BranchGraphReader {
    private final BranchGraphRepository repository;
    private final FamilyGraphMapper mapper;

    public BranchGraphResponse graph(FamilyTree tree, boolean owner, List<FamilyBranch> branches,
            FamilyBranch expanded, Long focus, int depth, int maxNodes, int maxEdges, long afterRootId) {
        Map<Long, FamilyMember> nodes = new LinkedHashMap<>();
        Map<Long, FamilyRelationship> edges = new LinkedHashMap<>();
        List<FamilyMember> roots = focus == null
                ? repository.roots(tree.getId(), owner, afterRootId, maxNodes + 1)
                : repository.members(tree.getId(), owner, List.of(focus));
        if (focus != null && roots.isEmpty()) {
            throw new ResourceNotFoundException("FamilyMember", focus);
        }
        roots.stream().limit(maxNodes).forEach(m -> nodes.put(m.getId(), m));
        Long nextRoot = roots.size() > maxNodes ? roots.get(maxNodes - 1).getId() : null;
        boolean limited = nextRoot != null;
        Set<Long> collapsed = new HashSet<>();
        for (FamilyBranch branch : branches) {
            if (branch.getStatus() == BranchStatus.ACTIVE && branch.getRootMember() != null
                    && (owner || !branch.getRootMember().isArchived())
                    && (expanded == null || !expanded.getId().equals(branch.getId()))) {
                collapsed.add(branch.getRootMember().getId());
            }
        }
        Set<Long> visited = new HashSet<>();
        List<Long> frontier = new ArrayList<>(nodes.keySet());
        for (int level = 0; level < depth && !frontier.isEmpty(); level++) {
            List<Long> parents = frontier.stream().filter(id -> !collapsed.contains(id) && visited.add(id)).toList();
            List<Long> next = new ArrayList<>();
            var children = repository.adjacent(tree.getId(), owner, parents, BranchExpansionKind.CHILDREN,
                    0, maxEdges - edges.size() + 1);
            for (FamilyRelationship edge : children) {
                FamilyMember child = edge.getToMember();
                if (edges.size() >= maxEdges || !nodes.containsKey(child.getId()) && nodes.size() >= maxNodes) {
                    limited = true;
                    continue;
                }
                nodes.putIfAbsent(child.getId(), child);
                edges.put(edge.getId(), edge);
                next.add(child.getId());
            }
            frontier = next;
        }
        Set<Long> lineage = Set.copyOf(nodes.keySet());
        var partners = repository.adjacent(tree.getId(), owner, lineage, BranchExpansionKind.PARTNERS,
                0, maxEdges - edges.size() + 1);
        for (FamilyRelationship edge : partners) {
            FamilyMember partner = lineage.contains(edge.getFromMember().getId())
                    ? edge.getToMember() : edge.getFromMember();
            if (edges.size() >= maxEdges || !nodes.containsKey(partner.getId()) && nodes.size() >= maxNodes) {
                limited = true;
                continue;
            }
            nodes.putIfAbsent(partner.getId(), partner);
            edges.put(edge.getId(), edge);
        }
        // Preserve additional accepted facts between selected people without dropping connecting edges.
        for (var edge : repository.internal(tree.getId(), owner, nodes.keySet(), edges.keySet(),
                maxEdges - edges.size() + 1)) {
            if (edges.size() >= maxEdges) {
                limited = true;
                break;
            }
            edges.put(edge.getId(), edge);
        }
        return response(tree, owner, branches, expanded, focus, depth, nodes, edges, limited, nextRoot, null);
    }

    public BranchGraphResponse expand(FamilyTree tree, boolean owner, List<FamilyBranch> branches,
            long memberId, BranchExpansionKind kind, long afterId, int limit) {
        var found = repository.members(tree.getId(), owner, List.of(memberId));
        if (found.isEmpty()) {
            throw new ResourceNotFoundException("FamilyMember", memberId);
        }
        Map<Long, FamilyMember> nodes = new LinkedHashMap<>();
        nodes.put(memberId, found.get(0));
        Map<Long, FamilyRelationship> edges = new LinkedHashMap<>();
        var page = repository.adjacent(tree.getId(), owner, List.of(memberId), kind, afterId, limit + 1);
        page.stream().limit(limit).forEach(edge -> {
            nodes.putIfAbsent(edge.getFromMember().getId(), edge.getFromMember());
            nodes.putIfAbsent(edge.getToMember().getId(), edge.getToMember());
            edges.put(edge.getId(), edge);
        });
        Long next = page.size() > limit ? page.get(limit - 1).getId() : null;
        FamilyBranch expanded = kind == BranchExpansionKind.CHILDREN ? branches.stream()
                .filter(b -> b.getStatus() == BranchStatus.ACTIVE && b.getRootMember() != null
                        && b.getRootMember().getId().equals(memberId)).findFirst().orElse(null) : null;
        return response(tree, owner, branches, expanded, memberId, 1, nodes, edges, next != null, null,
                new BranchGraphResponse.Expansion(memberId, kind, afterId, next));
    }

    private BranchGraphResponse response(FamilyTree tree, boolean owner, List<FamilyBranch> branches,
            FamilyBranch expanded, Long focus, int depth, Map<Long, FamilyMember> nodes,
            Map<Long, FamilyRelationship> edges, boolean limited, Long nextRoot,
            BranchGraphResponse.Expansion expansion) {
        Map<Long, Long> children = new LinkedHashMap<>(repository.continuations(tree.getId(), owner,
                nodes.keySet(), edges.keySet(), BranchExpansionKind.CHILDREN));
        Map<Long, Long> partners = new LinkedHashMap<>(repository.continuations(tree.getId(), owner,
                nodes.keySet(), edges.keySet(), BranchExpansionKind.PARTNERS));
        if (expansion != null) {
            var cursors = expansion.kind() == BranchExpansionKind.CHILDREN ? children : partners;
            cursors.remove(expansion.memberId());
            if (expansion.nextAfterRelationshipId() != null) {
                cursors.put(expansion.memberId(), expansion.nextAfterRelationshipId());
            }
        }
        List<BranchGraphResponse.Continuation> continuations = nodes.keySet().stream()
                .filter(id -> children.containsKey(id) || partners.containsKey(id))
                .map(id -> new BranchGraphResponse.Continuation(id, children.get(id), partners.get(id))).toList();
        Set<Long> visibleBranchIds = new HashSet<>();
        branches.stream().filter(b -> b.getStatus() == BranchStatus.ACTIVE && b.getRootMember() != null
                && (owner || !b.getRootMember().isArchived())
                && nodes.containsKey(b.getRootMember().getId())).forEach(b -> visibleBranchIds.add(b.getId()));
        List<BranchGraphResponse.Marker> markers = branches.stream().filter(b -> visibleBranchIds.contains(b.getId()))
                .map(b -> new BranchGraphResponse.Marker(b.getId(), b.getVersion(), b.getName(), b.getRootMember().getId(),
                        b.getParentBranch() != null && visibleBranchIds.contains(b.getParentBranch().getId())
                                ? b.getParentBranch().getId() : null,
                        expanded == null || !expanded.getId().equals(b.getId()), children.containsKey(b.getRootMember().getId())))
                .toList();
        var graph = new FamilyGraphResponse(tree.getId(), tree.getVersion(), focus, GraphDirection.DESCENDANTS, depth,
                nodes.values().stream().map(this::node).toList(),
                edges.values().stream().map(FamilyGraphSnapshot.Edge::from).map(mapper::toEdge).toList(), limited,
                limited || nextRoot != null || !continuations.isEmpty(), limited ? "LIMIT_REACHED" : "SCOPE_COMPLETE");
        return new BranchGraphResponse(expanded == null ? null : expanded.getId(),
                expanded == null ? null : expanded.getVersion(), graph, markers, continuations, nextRoot, expansion);
    }

    private FamilyGraphResponse.Node node(FamilyMember member) {
        if (member.isArchived()) {
            // Archived profiles remain structural connectors, without restoring profile details to graph readers.
            return new FamilyGraphResponse.Node(member.getId(), "Hồ sơ đã lưu trữ", null, null, null,
                    null, null, null, null, true, null, null);
        }
        return mapper.toNode(FamilyGraphSnapshot.Node.from(member));
    }
}
