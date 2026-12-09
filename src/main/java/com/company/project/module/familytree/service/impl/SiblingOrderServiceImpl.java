package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.SiblingOrderRequest;
import com.company.project.module.familytree.dto.response.SiblingOrderResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.SiblingOrderMapper;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.service.SiblingOrderService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class SiblingOrderServiceImpl implements SiblingOrderService {
    private final FamilyTreeAuthorization auth;
    private final FamilyMemberRepository members;
    private final FamilyRelationshipRepository edges;
    private final SiblingOrderAssertionRepository orders;
    private final SiblingOrderMapper mapper;

    private static boolean reachable(Long from, Long to, Map<Long, List<Long>> adjacency) {
        var seen = new HashSet<Long>();
        var queue = new ArrayDeque<Long>();
        queue.add(from);
        while (!queue.isEmpty()) {
            var id = queue.remove();
            if (id.equals(to)) {
                return true;
            }
            if (seen.add(id)) {
                queue.addAll(adjacency.getOrDefault(id, List.of()));
            }
        }
        return false;
    }

    private static void conflict(String code) {
        throw new GenealogyException(code, "Sibling order cannot be applied", HttpStatus.CONFLICT);
    }

    @Override
    @Transactional
    public SiblingOrderResponse create(Long treeId, SiblingOrderRequest request) {
        var tree = auth.lockTreeForWrite(treeId);
        if (request.getOlderMemberId().equals(request.getYoungerMemberId())) {
            conflict("ORDER_SELF");
        }
        var parent = member(treeId, request.getParentId());
        var older = member(treeId, request.getOlderMemberId());
        var younger = member(treeId, request.getYoungerMemberId());
        var accepted = edges.findByFamilyTreeIdAndStatus(treeId, RelationshipStatus.ACCEPTED);
        for (var child : List.of(older, younger)) {
            if (accepted.stream()
                    .noneMatch(
                            e ->
                                    e.getRelationshipType() == RelationshipType.PARENT_CHILD
                                            && e.getFromMember().getId().equals(parent.getId())
                                            && e.getToMember().getId().equals(child.getId()))) {
                conflict("ORDER_PARENT_GROUP_REQUIRED");
            }
        }
        var previous =
                orders.findAll((r, q, cb) -> cb.equal(r.get("parent").get("id"), parent.getId()));
        Map<Long, List<Long>> adjacency = new HashMap<>();
        for (var o : previous) {
            if (o.getOlderMember().getId().equals(older.getId())
                    && o.getYoungerMember().getId().equals(younger.getId())) {
                conflict("ORDER_DUPLICATE");
            }
            adjacency
                    .computeIfAbsent(o.getOlderMember().getId(), k -> new ArrayList<>())
                    .add(o.getYoungerMember().getId());
        }
        if (reachable(younger.getId(), older.getId(), adjacency)) {
            conflict("ORDER_CYCLE");
        }
        var order =
                SiblingOrderAssertion.builder()
                        .parent(parent)
                        .olderMember(older)
                        .youngerMember(younger)
                        .sourceNote(request.getSourceNote().trim())
                        .visibility(request.getVisibility())
                        .build();
        tree.setUpdatedAt(LocalDateTime.now());
        return mapper.response(orders.saveAndFlush(order));
    }

    private FamilyMember member(Long treeId, Long id) {
        var m =
                members.findByIdAndFamilyTreeId(id, treeId)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
        if (m.isArchived() || m.getMergedInto() != null) {
            conflict("MEMBER_INACTIVE");
        }
        return m;
    }

    @Override
    public PageResponse<SiblingOrderResponse> list(Long treeId, Pageable page) {
        var tree = auth.readTree(treeId);
        boolean owner = auth.isOwner(tree.getClan());
        Specification<SiblingOrderAssertion> scope =
                (r, q, cb) ->
                        cb.and(
                                cb.equal(r.get("parent").get("familyTree").get("id"), treeId),
                                cb.isFalse(r.get("parent").get("archived")),
                                cb.isFalse(r.get("olderMember").get("archived")),
                                cb.isFalse(r.get("youngerMember").get("archived")),
                                owner
                                        ? cb.conjunction()
                                        : cb.and(
                                                cb.equal(
                                                        r.get("visibility"),
                                                        GenealogyVisibility.MEMBERS_ONLY),
                                                cb.equal(
                                                        r.get("parent").get("visibility"),
                                                        GenealogyVisibility.MEMBERS_ONLY),
                                                cb.equal(
                                                        r.get("olderMember").get("visibility"),
                                                        GenealogyVisibility.MEMBERS_ONLY),
                                                cb.equal(
                                                        r.get("youngerMember").get("visibility"),
                                                        GenealogyVisibility.MEMBERS_ONLY)));
        return PageResponse.from(
                orders.findAll(scope, page)
                        .map(
                                o -> {
                                    var dto = mapper.response(o);
                                    return owner
                                            ? dto
                                            : new SiblingOrderResponse(
                                                    dto.id(),
                                                    dto.version(),
                                                    dto.parentId(),
                                                    dto.olderMemberId(),
                                                    dto.youngerMemberId(),
                                                    dto.visibility(),
                                                    null);
                                }));
    }

    @Override
    @Transactional
    public void delete(Long treeId, Long id, long version) {
        var tree = auth.lockTreeForWrite(treeId);
        var order =
                orders.findById(id)
                        .filter(o -> o.getParent().getFamilyTree().getId().equals(treeId))
                        .orElseThrow(() -> new ResourceNotFoundException("SiblingOrder", id));
        if (order.getVersion() != version) {
            conflict("VERSION_CONFLICT");
        }
        order.getParent().requireEditableGenealogy();
        order.getOlderMember().requireEditableGenealogy();
        order.getYoungerMember().requireEditableGenealogy();
        orders.delete(order);
        tree.setUpdatedAt(LocalDateTime.now());
        orders.flush();
    }
}
