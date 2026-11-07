package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.CreateFamilyRelationshipRequest;
import com.company.project.module.familytree.dto.response.FamilyRelationshipResponse;
import com.company.project.module.familytree.entity.FamilyRelationship;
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
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;
import com.company.project.module.familytree.validator.RelationshipRequestValidator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.Period;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class FamilyRelationshipServiceImpl implements FamilyRelationshipService {
    private final FamilyTreeAuthorization authorization;
    private final FamilyMemberRepository members;
    private final FamilyRelationshipRepository relationships;
    private final FamilyRelationshipInvariantService relationshipInvariants;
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
        return saveNew(edge);
    }

    @Override
    @Transactional
    public FamilyRelationshipResponse create(Long treeId, CreateFamilyRelationshipRequest data) {
        FamilyTree tree = authorization.lockTreeForWrite(treeId);
        FamilyRelationship edge = FamilyRelationship.builder().familyTree(tree).build();
        apply(edge, data, null);
        return saveNew(edge);
    }

    private FamilyRelationshipResponse saveNew(FamilyRelationship edge) {
        relationshipInvariants.validate(edge);
        FamilyRelationship saved = relationships.saveAndFlush(edge);
        touchTrees(edge);
        audit.record(edge.getFamilyTree(), "CREATE", "RELATIONSHIP", saved.getId(), null, saved.getVersion());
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
        relationshipInvariants.validate(candidate);
        touchTrees(edge);
        mapper.copy(candidate, edge);
        touchTrees(edge);
        edge.setUpdatedAt(LocalDateTime.now());
        tree.setUpdatedAt(LocalDateTime.now());
        relationships.flush();
        audit.record(
                tree,
                "UPDATE",
                "RELATIONSHIP",
                id,
                body.get("expectedVersion").longValue(),
                edge.getVersion());
        return response(edge);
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
        edge.setDescription(data.getDescription());
        edge.setAssertedGenerations(data.getAssertedGenerations());
        boolean parentEpisode =
                data.getRelationshipType() == RelationshipType.PARENT_CHILD
                        && data.getParentageKind() != ParentageKind.BIOLOGICAL;
        if (partnership || parentEpisode) {
            edge.setEpisode(
                    data.getEpisode() == null ? UUID.randomUUID().toString() : data.getEpisode());
            edge.setPartnershipState(
                    partnership
                            ? (data.getPartnershipState() == null
                                    ? PartnershipState.UNKNOWN
                                    : data.getPartnershipState())
                            : null);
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
        return PageResponse.from(relationships.findAll(spec, page).map(mapper::toResponse));
    }

    private FamilyRelationshipResponse response(FamilyRelationship edge) {
        var dto = mapper.toResponse(edge);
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
                    relationships
                            .findByFamilyTreeClanIdAndStatus(
                                    edge.getFamilyTree().getClan().getId(), RelationshipStatus.ACCEPTED)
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
        return dto;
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

    private void touchTrees(FamilyRelationship edge) {
        LocalDateTime now = LocalDateTime.now();
        edge.getFromMember().getFamilyTree().setUpdatedAt(now);
        edge.getToMember().getFamilyTree().setUpdatedAt(now);
    }
}
