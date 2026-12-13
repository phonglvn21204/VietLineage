package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.support.BranchAccess;
import com.company.project.module.familytree.dto.request.CreateFamilyRelationshipRequest;
import com.company.project.module.familytree.dto.response.FamilyRelationshipResponse;
import com.company.project.module.familytree.dto.response.PartnershipReviewResponse;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.FamilyRelationshipMapper;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.service.FamilyRelationshipService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.familytree.support.kinship.VietnamConsanguinityChecker;
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;
import com.company.project.module.familytree.validator.RelationshipRequestValidator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Set;
import java.time.Period;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class FamilyRelationshipServiceImpl implements FamilyRelationshipService {
    private final FamilyTreeAuthorization authorization;
    private final BranchAccess branchAccess;
    private final FamilyMemberRepository members;
    private final FamilyRelationshipRepository relationships;
    private final FamilyRelationshipInvariantService relationshipInvariants;
    private final EntityManager entityManager;
    private final VietnamConsanguinityChecker consanguinity;
    private final RelationshipRequestValidator requestValidator;
    private final FamilyRelationshipMapper mapper;
    private final ObjectMapper json;
    private final GenealogyAudit audit;

    @Override
    @Transactional
    public FamilyRelationshipResponse createInClan(Long clanId, CreateFamilyRelationshipRequest data) {
        authorization.lockClanForWrite(clanId);
        FamilyRelationship edge = new FamilyRelationship();
        apply(edge, data, clanId);
        if (data.getRelationshipType() == RelationshipType.PARENT_CHILD && data.getParentageKind() == ParentageKind.BIOLOGICAL) {
            validateBiologicalChildParents(edge, data, clanId);
        }
        saveNew(edge);
        autoCreateOtherParentEdgeIfMissing(edge, data, clanId);
        return response(edge);
    }

    @Override
    @Transactional
    public FamilyRelationshipResponse create(Long treeId, CreateFamilyRelationshipRequest data) {
        FamilyTree tree = authorization.lockTreeForWrite(treeId);
        FamilyRelationship edge = FamilyRelationship.builder().familyTree(tree).build();
        apply(edge, data, null);
        if (data.getRelationshipType() == RelationshipType.PARENT_CHILD && data.getParentageKind() == ParentageKind.BIOLOGICAL) {
            validateBiologicalChildParents(edge, data, null);
        }
        saveNew(edge);
        autoCreateOtherParentEdgeIfMissing(edge, data, null);
        return response(edge);
    }

    @Override
    @Transactional
    public FamilyRelationshipResponse createInBranch(Long treeId, Long branchId, CreateFamilyRelationshipRequest data) {
        return attachNewBranchMember(treeId, branchId, data, null);
    }

    @Override
    @Transactional
    public FamilyRelationshipResponse attachNewBranchMember(Long treeId, Long branchId,
            CreateFamilyRelationshipRequest data, Long newMemberId) {
        FamilyBranch branch = branchAccess.lockForWrite(treeId, branchId);
        FamilyRelationship edge = FamilyRelationship.builder().familyTree(branch.getTree()).build();
        apply(edge, data, null);
        requireBranchEdge(branch, edge, newMemberId);
        if (data.getOtherParentId() != null) {
            branchAccess.requireMember(branch, members.findById(data.getOtherParentId())
                    .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", data.getOtherParentId())));
        }
        if (data.getRelationshipType() == RelationshipType.PARENT_CHILD && data.getParentageKind() == ParentageKind.BIOLOGICAL) {
            validateBiologicalChildParents(edge, data, null);
        }
        saveNew(edge);
        autoCreateOtherParentEdgeIfMissing(edge, data, null);
        branchAccess.requireMember(branch, edge.getToMember());
        return response(edge);
    }

    @Override
    @Transactional
    public FamilyRelationshipResponse updateInBranch(Long treeId, Long branchId, Long id, JsonNode body) {
        FamilyBranch branch = branchAccess.lockForWrite(treeId, branchId);
        FamilyRelationship edge = find(treeId, id);
        requireBranchEdge(branch, edge, null);
        requestValidator.requirePatchShape(body);
        // Moving endpoints or removing an accepted link can reassign entire descendant branches.
        for (String field : List.of("fromMemberId", "toMemberId", "relationshipType", "status", "otherParentId", "historicalRecordReason")) {
            if (body.has(field)) {
                throw new AccessDeniedException("Structural relationship changes require the clan owner");
            }
        }
        if (body.has("visibility") && !"MEMBERS_ONLY".equals(body.get("visibility").asText())) {
            throw new AccessDeniedException("Branch relationships must remain member-visible");
        }
        return updateEdge(edge, body, null);
    }

    private void requireBranchEdge(FamilyBranch branch, FamilyRelationship edge, Long newMemberId) {
        if (edge.getStatus() != RelationshipStatus.ACCEPTED || edge.getVisibility() != GenealogyVisibility.MEMBERS_ONLY) {
            throw new AccessDeniedException("Only accepted member-visible relationships can be managed by a branch");
        }
        branchAccess.requireMember(branch, edge.getFromMember());
        if (newMemberId == null || !newMemberId.equals(edge.getToMember().getId())) {
            branchAccess.requireMember(branch, edge.getToMember());
        }
    }

    private FamilyRelationshipResponse saveNew(FamilyRelationship edge) {
        if (edge.getHistoricalRecordReason() != null) {
            authorization.requireWrite(edge.getFamilyTree().getClan());
        }
        relationshipInvariants.validate(edge);
        FamilyRelationship saved = relationships.saveAndFlush(edge);
        FamilyTree fromTree = edge.getFromMember().getFamilyTree();
        FamilyTree toTree = edge.getToMember().getFamilyTree();
        long fromVersion = fromTree.getVersion();
        long toVersion = toTree.getVersion();
        touchTrees(edge);
        relationships.flush();
        // A creation must invalidate each endpoint tree even when its timestamp is unchanged.
        // The existing clan write lock and transaction already protect these same trees.
        if (fromTree.getVersion() == fromVersion) {
            entityManager.lock(fromTree, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        }
        if (!fromTree.getId().equals(toTree.getId()) && toTree.getVersion() == toVersion) {
            entityManager.lock(toTree, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        }
        audit.record(edge.getFamilyTree(), "CREATE", "RELATIONSHIP", saved.getId(), null, saved.getVersion());
        recordHistoricalAttestation(saved);
        return response(saved);
    }

    @Override
    @Transactional
    public FamilyRelationshipResponse update(Long treeId, Long id, JsonNode body) {
        authorization.lockTreeForWrite(treeId);
        FamilyRelationship edge = find(treeId, id);
        return updateEdge(edge, body, null);
    }

    @Override
    @Transactional
    public FamilyRelationshipResponse updateInClan(Long clanId, Long id, JsonNode body) {
        authorization.lockClanForWrite(clanId);
        return updateEdge(findInClan(clanId, id), body, clanId);
    }

    private FamilyRelationshipResponse updateEdge(FamilyRelationship edge, JsonNode body, Long clanId) {
        edge.getFromMember().requireEditableGenealogy();
        edge.getToMember().requireEditableGenealogy();
        FamilyTree tree = edge.getFamilyTree();
        Long id = edge.getId();
        requestValidator.requirePatchShape(body);
        if (edge.getVersion() != body.get("expectedVersion").longValue()) {
            throw new GenealogyException(
                    "VERSION_CONFLICT", "Relationship has changed", HttpStatus.CONFLICT);
        }
        ObjectNode changed = json.valueToTree(mapper.toResponse(edge));
        changed.remove(List.of("id", "familyTreeId", "version"));
        changed.remove("warnings");
        changed.remove("affectedPartnerships");
        changed.remove("affectedPartnershipsTruncated");
        body.fields()
                .forEachRemaining(
                        f -> {
                            if (!f.getKey().equals("expectedVersion")) {
                                changed.set(f.getKey(), f.getValue());
                            }
                        });
        CreateFamilyRelationshipRequest data =
                requestValidator.parsePatch(json, changed, CreateFamilyRelationshipRequest.class);
        FamilyRelationship candidate = FamilyRelationship.builder().id(id).familyTree(tree).build();
        apply(candidate, data, clanId);
        if (body.has("historicalRecordReason")) {
            authorization.requireWrite(candidate.getFamilyTree().getClan());
        }
        // An attestation for a different pair/episode cannot be silently reused.
        if ((!Objects.equals(edge.getFromMember().getId(), candidate.getFromMember().getId())
                || !Objects.equals(edge.getToMember().getId(), candidate.getToMember().getId())
                || edge.getRelationshipType() != candidate.getRelationshipType()
                || !Objects.equals(edge.getEpisode(), candidate.getEpisode())
                || edge.getStatus() != candidate.getStatus()
                || (edge.getHistoricalRecordReason() != null
                        && !Objects.equals(edge.getSourceNote(), candidate.getSourceNote()))
                || (candidate.getPartnershipState() == PartnershipState.ACTIVE
                        && edge.getPartnershipState() != candidate.getPartnershipState()))
                && !body.has("historicalRecordReason")) {
            candidate.setHistoricalRecordReason(null);
        }
        if (!Objects.equals(edge.getHistoricalRecordReason(), candidate.getHistoricalRecordReason())) {
            authorization.requireWrite(candidate.getFamilyTree().getClan());
        }
        relationshipInvariants.validateUpdate(edge, candidate);
        Map<Long, FamilyTree> affectedTrees = new LinkedHashMap<>();
        affectedTrees.put(edge.getFromMember().getFamilyTree().getId(), edge.getFromMember().getFamilyTree());
        affectedTrees.put(edge.getToMember().getFamilyTree().getId(), edge.getToMember().getFamilyTree());
        affectedTrees.put(candidate.getFromMember().getFamilyTree().getId(), candidate.getFromMember().getFamilyTree());
        affectedTrees.put(candidate.getToMember().getFamilyTree().getId(), candidate.getToMember().getFamilyTree());
        Map<Long, Long> treeVersions = new LinkedHashMap<>();
        affectedTrees.forEach((treeId, affectedTree) -> treeVersions.put(treeId, affectedTree.getVersion()));
        touchTrees(edge);
        mapper.copy(candidate, edge);
        touchTrees(edge);
        edge.setUpdatedAt(LocalDateTime.now());
        tree.setUpdatedAt(LocalDateTime.now());
        relationships.flush();
        // An update must invalidate every endpoint tree even when its timestamp is unchanged.
        // The existing tree/clan write lock and transaction already protect this write.
        affectedTrees.forEach(
                (treeId, affectedTree) -> {
                    if (affectedTree.getVersion() == treeVersions.get(treeId)) {
                        entityManager.lock(affectedTree, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
                    }
                });
        audit.record(
                tree,
                "UPDATE",
                "RELATIONSHIP",
                id,
                body.get("expectedVersion").longValue(),
                edge.getVersion());
        if (body.has("historicalRecordReason")) {
            recordHistoricalAttestation(edge);
            if (edge.getHistoricalRecordReason() == null) {
                audit.record(edge.getFamilyTree(), "CLEAR_HISTORY", "RELATIONSHIP",
                        edge.getId(), null, edge.getVersion());
            }
        }
        return response(edge);
    }

    private void recordHistoricalAttestation(FamilyRelationship edge) {
        if (edge.getHistoricalRecordReason() != null) {
            audit.record(edge.getFamilyTree(), "ATTEST_HISTORY", "RELATIONSHIP",
                    edge.getId(), null, edge.getVersion());
        }
    }

    private void apply(FamilyRelationship edge, CreateFamilyRelationshipRequest data, Long clanId) {
        requestValidator.validateRequest(data);
        Long fromId = data.getFromMemberId(), toId = data.getToMemberId();
        boolean partnership = RelationshipType.isPartnership(data.getRelationshipType());
        if ((partnership || data.getRelationshipType() == RelationshipType.SIBLING_ASSERTION)
                && fromId > toId) {
            Long swap = fromId;
            fromId = toId;
            toId = swap;
        }
        edge.setFromMember(
                (clanId == null
                        ? members.findByIdAndFamilyTreeId(fromId, edge.getFamilyTree().getId())
                        : members.findByIdAndFamilyTreeClanId(fromId, clanId))
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "FamilyMember", data.getFromMemberId())));
        edge.setToMember(
                (clanId == null
                        ? members.findByIdAndFamilyTreeId(toId, edge.getFamilyTree().getId())
                        : members.findByIdAndFamilyTreeClanId(toId, clanId))
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "FamilyMember", data.getToMemberId())));
        edge.setFamilyTree(edge.getFromMember().getFamilyTree());
        edge.setRelationshipType(data.getRelationshipType());
        edge.setParentageKind(data.getParentageKind());
        edge.setParentRole(data.getParentRole());
        edge.setStatus(data.getStatus() == null ? RelationshipStatus.ACCEPTED : data.getStatus());
        edge.setVisibility(data.getVisibility());
        edge.setValidFrom(data.getValidFrom());
        edge.setValidUntil(data.getValidUntil());
        edge.setSourceNote(data.getSourceNote().strip());
        edge.setHistoricalRecordReason(data.getHistoricalRecordReason() == null
                ? null : data.getHistoricalRecordReason().strip());
        edge.setDescription(data.getDescription());
        edge.setAssertedGenerations(data.getAssertedGenerations());
        boolean parentEpisode =
                data.getRelationshipType() == RelationshipType.PARENT_CHILD
                        && data.getParentageKind() != ParentageKind.BIOLOGICAL;
        if (partnership || parentEpisode) {
            if (partnership) {
                requestValidator.validatePartnershipRules(data);
            }
            edge.setEpisode(
                    data.getEpisode() == null ? UUID.randomUUID().toString() : data.getEpisode());
            edge.setPartnershipState(partnership ? data.getPartnershipState() : null);
            requestValidator.validateEpisodeRules(data, parentEpisode, edge.getEpisode());
        } else {
            requestValidator.validateNoEpisode(data);
            edge.setEpisode(null);
            edge.setPartnershipState(null);
        }
        requestValidator.validateParentageKindApplicability(data);
    }

    @Override
    public FamilyRelationshipResponse get(Long treeId, Long id) {
        authorization.readTree(treeId);
        FamilyRelationship edge = find(treeId, id);
        return readable(edge);
    }

    @Override
    public FamilyRelationshipResponse getInClan(Long clanId, Long id) {
        authorization.readClan(clanId);
        return readable(findInClan(clanId, id));
    }

    private FamilyRelationshipResponse readable(FamilyRelationship edge) {
        authorization.requireMemberRead(edge.getFromMember());
        authorization.requireMemberRead(edge.getToMember());
        if (!authorization.isOwner(edge.getFamilyTree().getClan())
                && (edge.getVisibility() != GenealogyVisibility.MEMBERS_ONLY
                        || edge.getStatus() != RelationshipStatus.ACCEPTED)) {
            throw new ResourceNotFoundException("FamilyRelationship", edge.getId());
        }
        return response(edge);
    }

    @Override
    public PageResponse<FamilyRelationshipResponse> list(Long treeId, Pageable page) {
        FamilyTree tree = authorization.readTree(treeId);
        boolean owner = authorization.isOwner(tree.getClan());
        return listScope(treeId, null, owner, page);
    }

    @Override
    public PageResponse<FamilyRelationshipResponse> listInClan(Long clanId, Pageable page) {
        boolean owner = authorization.isOwner(authorization.readClan(clanId));
        return listScope(null, clanId, owner, page);
    }

    private PageResponse<FamilyRelationshipResponse> listScope(Long treeId, Long clanId, boolean owner, Pageable page) {
        Specification<FamilyRelationship> spec =
                (r, q, cb) ->
                        cb.and(
                                clanId == null
                                        ? cb.and(cb.equal(r.get("familyTree").get("id"), treeId),
                                                cb.equal(r.get("fromMember").get("familyTree").get("id"), treeId),
                                                cb.equal(r.get("toMember").get("familyTree").get("id"), treeId))
                                        : cb.and(cb.equal(r.get("familyTree").get("clan").get("id"), clanId),
                                                cb.equal(r.get("fromMember").get("familyTree").get("clan").get("id"), clanId),
                                                cb.equal(r.get("toMember").get("familyTree").get("clan").get("id"), clanId)),
                                cb.isFalse(r.get("fromMember").get("archived")),
                                cb.isFalse(r.get("toMember").get("archived")),
                                owner
                                        ? cb.conjunction()
                                        : cb.and(
                                                cb.equal(
                                                        r.get("visibility"),
                                                        GenealogyVisibility.MEMBERS_ONLY),
                                                cb.equal(
                                                        r.get("status"),
                                                        RelationshipStatus.ACCEPTED),
                                                cb.equal(
                                                        r.get("fromMember").get("visibility"),
                                                        GenealogyVisibility.MEMBERS_ONLY),
                                                cb.equal(
                                                        r.get("toMember").get("visibility"),
                                                        GenealogyVisibility.MEMBERS_ONLY)));
        var rows = relationships.findAll(spec, page);
        var evidence = owner && !rows.isEmpty()
                ? relationships.findByFamilyTreeClanIdAndStatus(
                        rows.getContent().get(0).getFamilyTree().getClan().getId(), RelationshipStatus.ACCEPTED)
                : List.<FamilyRelationship>of();
        return PageResponse.from(rows.map(edge -> response(edge, evidence, false)));
    }

    private FamilyRelationshipResponse response(FamilyRelationship edge) {
        var accepted = authorization.isOwner(edge.getFamilyTree().getClan())
                ? relationships.findByFamilyTreeClanIdAndStatus(
                        edge.getFamilyTree().getClan().getId(), RelationshipStatus.ACCEPTED)
                : List.<FamilyRelationship>of();
        return response(edge, accepted, true);
    }

    private FamilyRelationshipResponse response(
            FamilyRelationship edge, List<FamilyRelationship> accepted, boolean includeAffected) {
        var dto = mapper.toResponse(edge);
        if (!authorization.isOwner(edge.getFamilyTree().getClan())) {
            dto.setHistoricalRecordReason(null);
            return dto;
        }
        if (authorization.isOwner(edge.getFamilyTree().getClan())
                && edge.getRelationshipType() == RelationshipType.PARENT_CHILD
                && edge.getParentageKind() == ParentageKind.BIOLOGICAL) {
            var parent = FamilyGraphSnapshot.Node.from(edge.getFromMember());
            var child = FamilyGraphSnapshot.Node.from(edge.getToMember());
            if (parent.latestBirth() != null
                    && child.earliestBirth() != null
                    && parent.earliestBirth() != null
                    && child.latestBirth() != null) {
                int
                        youngest =
                                Period.between(parent.latestBirth(), child.earliestBirth())
                                        .getYears(),
                        oldest =
                                Period.between(parent.earliestBirth(), child.latestBirth())
                                        .getYears();
                if (oldest < 12 || youngest > 70) {
                    dto.setWarnings(List.of("UNUSUAL_BIOLOGICAL_PARENT_AGE_REVIEW_SOURCE"));
                }
            }
        }
        if (authorization.isOwner(edge.getFamilyTree().getClan())
                && RelationshipType.isPartnership(edge.getRelationshipType())) {
            boolean overlap =
                    accepted
                            .stream()
                            .filter(
                                    e ->
                                            !Objects.equals(e.getId(), edge.getId())
                                                    && RelationshipType.isPartnership(
                                                            e.getRelationshipType()))
                            .filter(
                                    e ->
                                            e.getFromMember()
                                                            .getId()
                                                            .equals(edge.getFromMember().getId())
                                                    || e.getToMember()
                                                            .getId()
                                                            .equals(edge.getFromMember().getId())
                                                    || e.getFromMember()
                                                            .getId()
                                                            .equals(edge.getToMember().getId())
                                                    || e.getToMember()
                                                            .getId()
                                                            .equals(edge.getToMember().getId()))
                            .anyMatch(e -> !endsBefore(e, edge) && !endsBefore(edge, e));
            if (overlap) {
                dto.setWarnings(List.of("PARTNERSHIP_PERIODS_MAY_OVERLAP"));
            }
        }
        if (authorization.isOwner(edge.getFamilyTree().getClan())
                && RelationshipType.isPartnership(edge.getRelationshipType())
                ) {
            var result = consanguinity.assessRelationships(accepted,
                    edge.getFromMember().getId(), edge.getToMember().getId());
            if (result.prohibited() || result.requiresReview() || result.limitReached()) {
                var warnings = new ArrayList<>(dto.getWarnings());
                warnings.add(result.limitReached() ? "CONSANGUINITY_CHECK_INCOMPLETE" : result.status());
                dto.setWarnings(warnings);
            }
        }
        if (includeAffected && !RelationshipType.isPartnership(edge.getRelationshipType())) {
            addAffectedPartnerships(dto, edge, accepted);
        }
        return dto;
    }

    private void addAffectedPartnerships(FamilyRelationshipResponse dto, FamilyRelationship changed,
            List<FamilyRelationship> accepted) {
        Set<Long> affected = new HashSet<>();
        var children = new HashMap<Long, List<Long>>();
        for (var relation : accepted) {
            if (RelationshipType.isAncestry(relation.getRelationshipType())) {
                children.computeIfAbsent(relation.getFromMember().getId(), key -> new ArrayList<>())
                        .add(relation.getToMember().getId());
            }
        }
        var queue = new ArrayDeque<Long>();
        queue.add(changed.getFromMember().getId());
        queue.add(changed.getToMember().getId());
        while (!queue.isEmpty() && affected.size() < 10_000) {
            Long id = queue.remove();
            if (affected.add(id)) {
                queue.addAll(children.getOrDefault(id, List.of()));
            }
        }
        var reviews = new ArrayList<PartnershipReviewResponse>();
        for (var relation : accepted) {
            if (!RelationshipType.isPartnership(relation.getRelationshipType())
                    || (!affected.contains(relation.getFromMember().getId())
                            && !affected.contains(relation.getToMember().getId()))) {
                continue;
            }
            var result = consanguinity.assessRelationships(accepted, relation.getFromMember().getId(),
                    relation.getToMember().getId());
            if (result.prohibited() || result.requiresReview() || result.limitReached()) {
                reviews.add(new PartnershipReviewResponse(relation.getId(),
                        result.limitReached() ? "CONSANGUINITY_CHECK_INCOMPLETE" : result.status()));
            }
        }
        dto.setAffectedPartnerships(reviews.stream().limit(100).toList());
        dto.setAffectedPartnershipsTruncated(!queue.isEmpty() || reviews.size() > 100);
    }

    private boolean endsBefore(FamilyRelationship first, FamilyRelationship next) {
        return first.getValidUntil() != null
                && next.getValidFrom() != null
                && first.getValidUntil().latest() != null
                && next.getValidFrom().earliest() != null
                && first.getValidUntil().latest().isBefore(next.getValidFrom().earliest());
    }

    private FamilyRelationship find(Long treeId, Long id) {
        return relationships
                .findByIdAndFamilyTreeId(id, treeId)
                .filter(edge -> treeId.equals(edge.getFromMember().getFamilyTree().getId())
                        && treeId.equals(edge.getToMember().getFamilyTree().getId()))
                .orElseThrow(() -> new ResourceNotFoundException("FamilyRelationship", id));
    }

    private FamilyRelationship findInClan(Long clanId, Long id) {
        return relationships.findByIdAndFamilyTreeClanId(id, clanId)
                .filter(edge -> clanId.equals(edge.getFromMember().getFamilyTree().getClan().getId())
                        && clanId.equals(edge.getToMember().getFamilyTree().getClan().getId()))
                .orElseThrow(() -> new ResourceNotFoundException("FamilyRelationship", id));
    }

    private void validateBiologicalChildParents(FamilyRelationship edge, CreateFamilyRelationshipRequest data, Long clanId) {
        if (data.getOtherParentId() == null) {
            throw new com.company.project.common.exception.BadRequestException("Biological child requires specifying the other parent (spouse)");
        }
        if (data.getOtherParentId().equals(data.getFromMemberId()) || data.getOtherParentId().equals(data.getToMemberId())) {
            throw new com.company.project.common.exception.BadRequestException("Other parent must be distinct from child and parent");
        }
        FamilyMember otherParent = (clanId == null
                ? members.findByIdAndFamilyTreeId(data.getOtherParentId(), edge.getFamilyTree().getId())
                : members.findByIdAndFamilyTreeClanId(data.getOtherParentId(), clanId))
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", data.getOtherParentId()));
        Long clanIdToCheck = edge.getFamilyTree().getClan().getId();
        boolean hasSpouse = relationships.findByFamilyTreeClanIdAndStatus(clanIdToCheck, RelationshipStatus.ACCEPTED)
                .stream()
                .anyMatch(r -> RelationshipType.isPartnership(r.getRelationshipType())
                        && ((r.getFromMember().getId().equals(data.getFromMemberId()) && r.getToMember().getId().equals(data.getOtherParentId()))
                            || (r.getFromMember().getId().equals(data.getOtherParentId()) && r.getToMember().getId().equals(data.getFromMemberId()))));
        if (!hasSpouse) {
            throw new com.company.project.common.exception.BadRequestException("Biological child requires an accepted spouse/partner relationship between the parents");
        }
    }

    private void autoCreateOtherParentEdgeIfMissing(FamilyRelationship edge, CreateFamilyRelationshipRequest data, Long clanId) {
        if (data.getRelationshipType() != RelationshipType.PARENT_CHILD
                || data.getParentageKind() != ParentageKind.BIOLOGICAL
                || data.getOtherParentId() == null) {
            return;
        }
        if (edge.getStatus() != RelationshipStatus.ACCEPTED) {
            return;
        }
        Long clanIdToCheck = edge.getFamilyTree().getClan().getId();
        boolean exists = relationships.findByFamilyTreeClanIdAndStatus(clanIdToCheck, RelationshipStatus.ACCEPTED)
                .stream()
                .anyMatch(r -> r.getRelationshipType() == RelationshipType.PARENT_CHILD
                        && r.getFromMember().getId().equals(data.getOtherParentId())
                        && r.getToMember().getId().equals(edge.getToMember().getId()));
        if (!exists) {
            FamilyMember otherParent = (clanId == null
                    ? members.findByIdAndFamilyTreeId(data.getOtherParentId(), edge.getFamilyTree().getId())
                    : members.findByIdAndFamilyTreeClanId(data.getOtherParentId(), clanId))
                    .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", data.getOtherParentId()));
            ParentRole otherRole = edge.getParentRole() == ParentRole.FATHER ? ParentRole.MOTHER
                    : (edge.getParentRole() == ParentRole.MOTHER ? ParentRole.FATHER : ParentRole.UNSPECIFIED);
            FamilyRelationship secondEdge = FamilyRelationship.builder()
                    .familyTree(otherParent.getFamilyTree())
                    .fromMember(otherParent)
                    .toMember(edge.getToMember())
                    .relationshipType(RelationshipType.PARENT_CHILD)
                    .parentageKind(ParentageKind.BIOLOGICAL)
                    .parentRole(otherRole)
                    .status(RelationshipStatus.ACCEPTED)
                    .visibility(edge.getVisibility())
                    .sourceNote(edge.getSourceNote())
                    .description(edge.getDescription())
                    .build();
            saveNew(secondEdge);
        }
    }

    private void touchTrees(FamilyRelationship edge) {
        LocalDateTime now = LocalDateTime.now();
        FamilyTree fromTree = edge.getFromMember().getFamilyTree();
        FamilyTree toTree = edge.getToMember().getFamilyTree();
        fromTree.setUpdatedAt(now);
        if (!Objects.equals(fromTree.getId(), toTree.getId())) {
            toTree.setUpdatedAt(now);
        }
    }
}
