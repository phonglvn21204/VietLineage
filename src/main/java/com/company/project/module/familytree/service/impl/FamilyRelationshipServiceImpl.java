package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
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
import com.company.project.module.familytree.support.FamilyRelationshipValidator;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.validation.Validator;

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
    private final FamilyRelationshipValidator relationshipValidator;
    private final FamilyRelationshipMapper mapper;
    private final ObjectMapper json;
    private final Validator validator;
    private final GenealogyAudit audit;

    @Override
    @Transactional
    public FamilyRelationshipResponse create(Long treeId, CreateFamilyRelationshipRequest data) {
        FamilyTree tree = authorization.writeTree(treeId);
        FamilyRelationship edge = FamilyRelationship.builder().familyTree(tree).build();
        apply(edge, data);
        relationshipValidator.validate(edge);
        FamilyRelationship saved = relationships.saveAndFlush(edge);
        tree.setUpdatedAt(LocalDateTime.now());
        audit.record(tree, "CREATE", "RELATIONSHIP", saved.getId(), null, saved.getVersion());
        return response(saved);
    }

    @Override
    @Transactional
    public FamilyRelationshipResponse update(Long treeId, Long id, JsonNode body) {
        FamilyTree tree = authorization.writeTree(treeId);
        FamilyRelationship edge = find(treeId, id);
        if (body == null
                || !body.isObject()
                || body.size() < 2
                || !body.has("expectedVersion")
                || !body.get("expectedVersion").isIntegralNumber()
                || !body.get("expectedVersion").canConvertToLong()) {
            throw new BadRequestException("Provide a relationship change and expectedVersion");
        }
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
        CreateFamilyRelationshipRequest data;
        try {
            ObjectMapper strict =
                    json.copy()
                            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                            .enable(
                                    DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                                    DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS);
            data = strict.treeToValue(changed, CreateFamilyRelationshipRequest.class);
        } catch (Exception ex) {
            throw new BadRequestException("Invalid relationship field");
        }
        FamilyRelationship candidate = FamilyRelationship.builder().id(id).familyTree(tree).build();
        apply(candidate, data);
        relationshipValidator.validate(candidate);
        mapper.copy(candidate, edge);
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

    private void apply(FamilyRelationship edge, CreateFamilyRelationshipRequest data) {
        if (!validator.validate(data).isEmpty()) {
            throw new BadRequestException("Invalid relationship");
        }
        Long fromId = data.getFromMemberId(), toId = data.getToMemberId();
        boolean partnership = FamilyRelationshipValidator.partnership(data.getRelationshipType());
        if ((partnership || data.getRelationshipType() == RelationshipType.SIBLING_ASSERTION)
                && fromId > toId) {
            Long swap = fromId;
            fromId = toId;
            toId = swap;
        }
        edge.setFromMember(
                members.findByIdAndFamilyTreeId(fromId, edge.getFamilyTree().getId())
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "FamilyMember", data.getFromMemberId())));
        edge.setToMember(
                members.findByIdAndFamilyTreeId(toId, edge.getFamilyTree().getId())
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "FamilyMember", data.getToMemberId())));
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
            if (parentEpisode && data.getPartnershipState() != null) {
                throw new BadRequestException("Partnership state requires SPOUSE/PARTNER");
            }
            edge.setPartnershipState(
                    partnership
                            ? (data.getPartnershipState() == null
                                    ? PartnershipState.UNKNOWN
                                    : data.getPartnershipState())
                            : null);
            if (edge.getEpisode().isBlank()) {
                throw new BadRequestException("Episode cannot be blank");
            }
        } else {
            if (data.getEpisode() != null || data.getPartnershipState() != null) {
                throw new BadRequestException(
                        "Episode requires partnership or adoptive/legal parentage");
            }
            edge.setEpisode(null);
            edge.setPartnershipState(null);
        }
        if (data.getRelationshipType() != RelationshipType.PARENT_CHILD
                && data.getRelationshipType() != RelationshipType.SIBLING_ASSERTION
                && data.getRelationshipType() != RelationshipType.ANCESTOR_ASSERTION
                && data.getParentageKind() != null) {
            throw new BadRequestException("Parentage kind does not apply to this relationship");
        }
    }

    @Override
    public FamilyRelationshipResponse get(Long treeId, Long id) {
        FamilyTree tree = authorization.readTree(treeId);
        FamilyRelationship edge = find(treeId, id);
        authorization.requireMemberRead(edge.getFromMember());
        authorization.requireMemberRead(edge.getToMember());
        if (!authorization.isOwner(tree.getClan())
                && (edge.getVisibility() != GenealogyVisibility.MEMBERS_ONLY
                        || edge.getStatus() != RelationshipStatus.ACCEPTED)) {
            throw new ResourceNotFoundException("FamilyRelationship", id);
        }
        return response(edge);
    }

    @Override
    public PageResponse<FamilyRelationshipResponse> list(Long treeId, Pageable page) {
        FamilyTree tree = authorization.readTree(treeId);
        boolean owner = authorization.isOwner(tree.getClan());
        Specification<FamilyRelationship> spec =
                (r, q, cb) ->
                        cb.and(
                                cb.equal(r.get("familyTree").get("id"), treeId),
                                cb.equal(r.get("fromMember").get("familyTree").get("id"), treeId),
                                cb.equal(r.get("toMember").get("familyTree").get("id"), treeId),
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
                && FamilyRelationshipValidator.partnership(edge.getRelationshipType())) {
            boolean overlap =
                    relationships
                            .findByFamilyTreeIdAndStatus(
                                    edge.getFamilyTree().getId(), RelationshipStatus.ACCEPTED)
                            .stream()
                            .filter(
                                    e ->
                                            !Objects.equals(e.getId(), edge.getId())
                                                    && FamilyRelationshipValidator.partnership(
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
                .orElseThrow(() -> new ResourceNotFoundException("FamilyRelationship", id));
    }
}
