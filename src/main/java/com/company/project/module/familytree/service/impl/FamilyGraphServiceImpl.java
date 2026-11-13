package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.familytree.dto.response.FamilyGraphResponse;
import com.company.project.module.familytree.dto.response.TreeNavigationGraphResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyLinkRequest;
import com.company.project.module.familytree.entity.TreeNavigationLink;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.enums.TreeNavigationStatus;
import com.company.project.module.familytree.mapper.FamilyGraphMapper;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.repository.ClanSharingGrantRepository;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.GenealogyLinkRequestRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.repository.TreeNavigationLinkRepository;
import com.company.project.module.familytree.service.FamilyGraphService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class FamilyGraphServiceImpl implements FamilyGraphService {
    private static final int SOURCE_NODE_LIMIT = 10_000,
            SOURCE_EDGE_LIMIT = 40_000,
            SOURCE_ORDER_LIMIT = 10_000;
    private final FamilyTreeAuthorization authorization;
    private final FamilyMemberRepository members;
    private final FamilyRelationshipRepository relationships;
    private final SiblingOrderAssertionRepository orders;
    private final FamilyGraphMapper mapper;
    private final GenealogyLinkRequestRepository linkRepository;
    private final ClanSharingGrantRepository sharingGrantRepository;
    private final TreeNavigationLinkRepository navigationLinks;

    @Override
    public FamilyGraphSnapshot snapshot(
            Long treeId, boolean includeArchived, Set<Long> requiredIds) {
        return snapshot(authorization.readTree(treeId), null, includeArchived, requiredIds);
    }

    @Override
    public FamilyGraphSnapshot clanSnapshot(
            Long clanId, Long settingsTreeId, boolean includeArchived, Set<Long> requiredIds) {
        var tree = authorization.readTree(settingsTreeId);
        if (!tree.getClan().getId().equals(clanId)) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
        return snapshot(tree, clanId, includeArchived, requiredIds);
    }

    @Override
    public FamilyGraphSnapshot crossClanSnapshot(
            Long clanId, Long linkedClanId, Long settingsTreeId, boolean includeArchived, Set<Long> requiredIds) {
        if (linkedClanId == null || linkedClanId.equals(clanId)) {
            throw new com.company.project.common.exception.BadRequestException("Linked clan must be different from primary clan");
        }
        var tree = authorization.readTree(settingsTreeId);
        if (!tree.getClan().getId().equals(clanId)) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
        List<GenealogyLinkRequest> acceptedLinks = linkRepository.findAcceptedLinksBetweenClans(clanId, linkedClanId);
        if (acceptedLinks.isEmpty()) {
            throw new AccessDeniedException("No accepted cross-clan link exists between these clans");
        }
        boolean activeGrantFromLinked = sharingGrantRepository.hasActiveGrant(linkedClanId, clanId);
        boolean activeGrantFromPrimary = sharingGrantRepository.hasActiveGrant(clanId, linkedClanId);
        if (!activeGrantFromLinked || !activeGrantFromPrimary) {
            throw new AccessDeniedException("Active data sharing grant required between clans");
        }

        FamilyGraphSnapshot primary = snapshot(tree, clanId, includeArchived, Set.of());
        Map<Long, FamilyGraphSnapshot.Node> combinedNodes = new LinkedHashMap<>(primary.nodes());

        Specification<FamilyMember> linkedVisible =
                (r, q, cb) ->
                        cb.and(
                                cb.equal(r.get("familyTree").get("clan").get("id"), linkedClanId),
                                cb.equal(r.get("visibility"), GenealogyVisibility.MEMBERS_ONLY),
                                cb.isFalse(r.get("archived")));
        var linkedMemberPage = members.findAll(linkedVisible, PageRequest.of(0, SOURCE_NODE_LIMIT, Sort.by("id")));
        linkedMemberPage.forEach(m -> combinedNodes.put(m.getId(), FamilyGraphSnapshot.Node.from(m)));

        Specification<FamilyRelationship> linkedEdgeScope =
                (r, q, cb) ->
                        cb.and(
                                cb.equal(r.get("familyTree").get("clan").get("id"), linkedClanId),
                                cb.equal(r.get("status"), RelationshipStatus.ACCEPTED),
                                cb.equal(r.get("visibility"), GenealogyVisibility.MEMBERS_ONLY));
        var linkedEdgePage = relationships.findAll(linkedEdgeScope, PageRequest.of(0, SOURCE_EDGE_LIMIT, Sort.by("id")));
        List<FamilyGraphSnapshot.Edge> combinedEdges = new ArrayList<>(primary.edges());
        linkedEdgePage.getContent().stream().map(FamilyGraphSnapshot.Edge::from).forEach(combinedEdges::add);

        Specification<SiblingOrderAssertion> linkedOrderScope =
                (r, q, cb) -> cb.equal(r.get("parent").get("familyTree").get("clan").get("id"), linkedClanId);
        List<FamilyGraphSnapshot.Order> combinedOrders = new ArrayList<>(primary.siblingOrders());
        orders.findAll(linkedOrderScope).stream()
                .map(o -> new FamilyGraphSnapshot.Order(o.getParent().getId(), o.getOlderMember().getId(), o.getYoungerMember().getId()))
                .forEach(combinedOrders::add);

        for (GenealogyLinkRequest link : acceptedLinks) {
            if (!combinedNodes.containsKey(link.getSourceMember().getId())) {
                members.findById(link.getSourceMember().getId())
                        .ifPresent(m -> combinedNodes.put(m.getId(), FamilyGraphSnapshot.Node.from(m)));
            }
            if (!combinedNodes.containsKey(link.getTargetMember().getId())) {
                members.findById(link.getTargetMember().getId())
                        .ifPresent(m -> combinedNodes.put(m.getId(), FamilyGraphSnapshot.Node.from(m)));
            }
            combinedEdges.add(new FamilyGraphSnapshot.Edge(
                    -link.getId(),
                    link.getRevision(),
                    link.getSourceMember().getId(),
                    link.getTargetMember().getId(),
                    link.getRelationshipType(),
                    link.getParentageKind() != null ? link.getParentageKind() : ParentageKind.BIOLOGICAL,
                    link.getParentRole(),
                    link.getRelationshipType() == RelationshipType.SPOUSE ? PartnershipState.ACTIVE : null,
                    null,
                    1,
                    null,
                    null
            ));
        }

        if (!requiredIds.isEmpty()) {
            for (Long reqId : requiredIds) {
                if (!combinedNodes.containsKey(reqId)) {
                    var m = members.findById(reqId);
                    if (m.isPresent()) {
                        Long cId = m.get().getFamilyTree().getClan().getId();
                        if (cId.equals(clanId) || cId.equals(linkedClanId)) {
                            combinedNodes.put(m.get().getId(), FamilyGraphSnapshot.Node.from(m.get()));
                        }
                    }
                }
            }
            if (!combinedNodes.keySet().containsAll(requiredIds)) {
                throw new ResourceNotFoundException("FamilyMember", 0L);
            }
        }

        boolean limited = primary.limitReached() || linkedMemberPage.getTotalElements() > SOURCE_NODE_LIMIT;
        return new FamilyGraphSnapshot(
                tree.getId(),
                tree.getVersion(),
                tree.getKinshipPolicy(),
                tree.getKinshipVocabulary(),
                tree.getKinshipJuniorAddress(),
                tree.getKinshipTermOverrides(),
                combinedNodes,
                combinedEdges,
                combinedOrders,
                limited);
    }

    private FamilyGraphSnapshot snapshot(
            FamilyTree tree, Long clanId, boolean includeArchived, Set<Long> requiredIds) {
        return snapshot(tree, clanId, includeArchived, requiredIds, false);
    }

    private FamilyGraphSnapshot snapshot(
            FamilyTree tree, Long clanId, boolean includeArchived, Set<Long> requiredIds, boolean shared) {
        Long treeId = tree.getId();
        boolean owner = !shared && authorization.isOwner(tree.getClan());
        if (includeArchived && !owner) {
            throw new AccessDeniedException("Archived profiles require the owner");
        }
        Specification<FamilyMember> visible =
                (r, q, cb) ->
                        cb.and(
                                inScope(cb, r.get("familyTree"), treeId, clanId),
                                owner
                                        ? cb.conjunction()
                                        : cb.equal(
                                                r.get("visibility"),
                                                GenealogyVisibility.MEMBERS_ONLY),
                                includeArchived ? cb.conjunction() : cb.isFalse(r.get("archived")));
        Map<Long, FamilyGraphSnapshot.Node> nodes = new LinkedHashMap<>();
        if (!requiredIds.isEmpty()) {
            Specification<FamilyMember> required =
                    visible.and((r, q, cb) -> r.get("id").in(requiredIds));
            var endpoints = members.findAll(required);
            if (endpoints.size() != requiredIds.size()) {
                throw new ResourceNotFoundException("FamilyMember", 0L);
            }
            endpoints.forEach(m -> nodes.put(m.getId(), FamilyGraphSnapshot.Node.from(m)));
        }
        var page = members.findAll(visible, PageRequest.of(0, SOURCE_NODE_LIMIT, Sort.by("id")));
        boolean limited = page.getTotalElements() > SOURCE_NODE_LIMIT;
        page.forEach(m -> nodes.put(m.getId(), FamilyGraphSnapshot.Node.from(m)));
        if (nodes.isEmpty()) {
            return new FamilyGraphSnapshot(
                    treeId,
                    tree.getVersion(),
                    tree.getKinshipPolicy(),
                    tree.getKinshipVocabulary(),
                    tree.getKinshipJuniorAddress(),
                    tree.getKinshipTermOverrides(),
                    nodes,
                    List.of(),
                    List.of(),
                    false);
        }
        long upperId =
                page.isEmpty() ? 0 : page.getContent().get(page.getNumberOfElements() - 1).getId();
        Specification<FamilyRelationship> edgeScope =
                (r, q, cb) ->
                        cb.and(
                                inScope(cb, r.get("familyTree"), treeId, clanId),
                                cb.equal(r.get("status"), RelationshipStatus.ACCEPTED),
                                loadedNode(
                                        cb,
                                        r.get("fromMember"),
                                        treeId,
                                        clanId,
                                        owner,
                                        includeArchived,
                                        upperId,
                                        requiredIds),
                                loadedNode(
                                        cb,
                                        r.get("toMember"),
                                        treeId,
                                        clanId,
                                        owner,
                                        includeArchived,
                                        upperId,
                                        requiredIds),
                                owner
                                        ? cb.conjunction()
                                        : cb.equal(
                                                r.get("visibility"),
                                                GenealogyVisibility.MEMBERS_ONLY));
        var edgePage =
                relationships.findAll(
                        edgeScope, PageRequest.of(0, SOURCE_EDGE_LIMIT, Sort.by("id")));
        limited |= edgePage.getTotalElements() > SOURCE_EDGE_LIMIT;
        Specification<SiblingOrderAssertion> orderScope =
                (r, q, cb) ->
                        cb.and(
                                loadedNode(
                                        cb,
                                        r.get("parent"),
                                        treeId,
                                        clanId,
                                        owner,
                                        includeArchived,
                                        upperId,
                                        requiredIds),
                                loadedNode(
                                        cb,
                                        r.get("olderMember"),
                                        treeId,
                                        clanId,
                                        owner,
                                        includeArchived,
                                        upperId,
                                        requiredIds),
                                loadedNode(
                                        cb,
                                        r.get("youngerMember"),
                                        treeId,
                                        clanId,
                                        owner,
                                        includeArchived,
                                        upperId,
                                        requiredIds),
                                owner
                                        ? cb.conjunction()
                                        : cb.equal(
                                                r.get("visibility"),
                                                GenealogyVisibility.MEMBERS_ONLY));
        var orderPage =
                orders.findAll(orderScope, PageRequest.of(0, SOURCE_ORDER_LIMIT, Sort.by("id")));
        limited |= orderPage.getTotalElements() > SOURCE_ORDER_LIMIT;
        return new FamilyGraphSnapshot(
                treeId,
                tree.getVersion(),
                tree.getKinshipPolicy(),
                tree.getKinshipVocabulary(),
                tree.getKinshipJuniorAddress(),
                tree.getKinshipTermOverrides(),
                nodes,
                edgePage.map(FamilyGraphSnapshot.Edge::from).getContent(),
                orderPage.stream()
                        .map(
                                o ->
                                        new FamilyGraphSnapshot.Order(
                                                o.getParent().getId(),
                                                o.getOlderMember().getId(),
                                                o.getYoungerMember().getId()))
                        .toList(),
                limited);
    }

    private Predicate inScope(CriteriaBuilder cb, Path<?> tree, Long treeId, Long clanId) {
        return clanId == null ? cb.equal(tree.get("id"), treeId)
                : cb.equal(tree.get("clan").get("id"), clanId);
    }

    private Predicate loadedNode(
            CriteriaBuilder cb,
            Path<FamilyMember> member,
            Long treeId,
            Long clanId,
            boolean owner,
            boolean archived,
            long upperId,
            Set<Long> requiredIds) {
        Predicate range = cb.le(member.get("id"), upperId);
        if (!requiredIds.isEmpty()) {
            range = cb.or(range, member.get("id").in(requiredIds));
        }
        return cb.and(
                inScope(cb, member.get("familyTree"), treeId, clanId),
                range,
                owner
                        ? cb.conjunction()
                        : cb.equal(member.get("visibility"), GenealogyVisibility.MEMBERS_ONLY),
                archived ? cb.conjunction() : cb.isFalse(member.get("archived")));
    }

    @Override
    public FamilyGraphResponse graph(
            Long treeId,
            Long focusId,
            GraphDirection direction,
            int depth,
            int maxNodes,
            int maxEdges,
            boolean archived) {
        FamilyGraphSnapshot source =
                snapshot(treeId, archived, focusId == null ? Set.of() : Set.of(focusId));
        return render(source, treeId, focusId, direction, depth, maxNodes, maxEdges);
    }

    @Override
    public TreeNavigationGraphResponse linkedGraph(Long linkId, GraphDirection direction, int depth,
            int maxNodes, int maxEdges) {
        TreeNavigationLink link = navigationLinks.findById(linkId)
                .orElseThrow(() -> new ResourceNotFoundException("TreeNavigationLink", linkId));
        authorization.readClan(link.getSourceClan().getId());
        if (link.getStatus() != TreeNavigationStatus.ACTIVE || link.getTargetTree() == null
                || !shareable(link.getSourceMember()) || !shareable(link.getTargetFocusMember())
                || link.getTargetClan() == null || link.getTargetClan().getOwner() == null
                || !link.getTargetTree().getClan().getId().equals(link.getTargetClan().getId())
                || !link.getTargetFocusMember().getFamilyTree().getId().equals(link.getTargetTree().getId())) {
            throw new ResourceNotFoundException("TreeNavigationLink", linkId);
        }
        var tree = link.getTargetTree();
        Long focusId = link.getTargetFocusMember().getId();
        FamilyGraphSnapshot loaded = snapshot(tree, null, false, Set.of(focusId), true);
        Map<Long, FamilyGraphSnapshot.Node> visible = new LinkedHashMap<>();
        members.findAllById(loaded.nodes().keySet()).stream().filter(FamilyGraphServiceImpl::shareable)
                .forEach(member -> visible.put(member.getId(), loaded.nodes().get(member.getId())));
        if (!visible.containsKey(focusId)) {
            throw new ResourceNotFoundException("TreeNavigationLink", linkId);
        }
        FamilyGraphSnapshot filtered = new FamilyGraphSnapshot(loaded.treeId(), loaded.version(), loaded.policy(),
                loaded.vocabulary(), loaded.juniorAddress(), loaded.termOverrides(), visible,
                loaded.edges().stream().filter(e -> visible.containsKey(e.fromMemberId())
                        && visible.containsKey(e.toMemberId())).toList(),
                loaded.siblingOrders().stream().filter(o -> visible.containsKey(o.parentId())
                        && visible.containsKey(o.olderMemberId()) && visible.containsKey(o.youngerMemberId())).toList(),
                loaded.limitReached());
        return new TreeNavigationGraphResponse(linkId, link.getLabel(), link.getSourceMember().getFamilyTree().getId(),
                tree.getId(), tree.getName(), tree.getClan().getName(),
                render(filtered, tree.getId(), focusId, direction, depth, maxNodes, maxEdges));
    }

    private static boolean shareable(FamilyMember member) {
        return member.getVisibility() == GenealogyVisibility.MEMBERS_ONLY && !member.isArchived()
                && member.getMergedInto() == null && !member.isErasurePending()
                && !member.isDirectIdentifiersRemoved();
    }

    private FamilyGraphResponse render(FamilyGraphSnapshot source, Long treeId, Long focusId,
            GraphDirection direction, int depth, int maxNodes, int maxEdges) {
        Set<Long> selected = new LinkedHashSet<>();
        boolean truncated = source.limitReached(), hasMore = false;
        if (focusId == null) {
            source.nodes().keySet().stream().limit(maxNodes).forEach(selected::add);
            truncated |= source.nodes().size() > maxNodes;
            hasMore = truncated;
        } else {
            Map<Long, List<FamilyGraphSnapshot.Edge>> adjacency = new HashMap<>();
            for (var edge : source.edges()) {
                if (direction == GraphDirection.FAMILY) {
                    adjacency
                            .computeIfAbsent(edge.fromMemberId(), k -> new ArrayList<>())
                            .add(edge);
                    adjacency.computeIfAbsent(edge.toMemberId(), k -> new ArrayList<>()).add(edge);
                } else if (edge.isParent()) {
                    adjacency
                            .computeIfAbsent(
                                    direction == GraphDirection.ANCESTORS
                                             ? edge.toMemberId()
                                             : edge.fromMemberId(),
                                    k -> new ArrayList<>())
                            .add(edge);
                }
            }
            record Step(Long id, int depth) {}
            ArrayDeque<Step> queue = new ArrayDeque<>();
            queue.add(new Step(focusId, 0));
            selected.add(focusId);
            while (!queue.isEmpty()) {
                var step = queue.remove();
                for (var edge : adjacency.getOrDefault(step.id(), List.of())) {
                    Long next =
                            edge.fromMemberId().equals(step.id())
                                    ? edge.toMemberId()
                                    : edge.fromMemberId();
                    if (selected.contains(next)) {
                        continue;
                    }
                    if (step.depth() >= depth) {
                        hasMore = true;
                        continue;
                    }
                    if (selected.size() >= maxNodes) {
                        truncated = true;
                        hasMore = true;
                        continue;
                    }
                    selected.add(next);
                    queue.add(new Step(next, step.depth() + 1));
                }
            }
        }
        var allEdges =
                source.edges().stream()
                        .filter(
                                e ->
                                        selected.contains(e.fromMemberId())
                                                && selected.contains(e.toMemberId()))
                        .toList();
        truncated |= allEdges.size() > maxEdges;
        return new FamilyGraphResponse(
                treeId,
                source.version(),
                focusId,
                direction,
                depth,
                selected.stream().map(source.nodes()::get).map(mapper::toNode).toList(),
                allEdges.stream().limit(maxEdges).map(mapper::toEdge).toList(),
                truncated,
                hasMore || truncated,
                truncated ? "LIMIT_REACHED" : "SCOPE_COMPLETE");
    }
}
