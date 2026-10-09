package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.CreateFamilyRelationshipRequest;
import com.company.project.module.familytree.dto.request.ProposalRequest;
import com.company.project.module.familytree.dto.request.ProposalReviewRequest;
import com.company.project.module.familytree.dto.request.UpdateFamilyMemberRequest;
import com.company.project.module.familytree.dto.response.GenealogyHistoryResponse;
import com.company.project.module.familytree.dto.response.ProposalResponse;
import com.company.project.module.familytree.entity.ChangeProposal;
import com.company.project.module.familytree.entity.ChangeReview;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.ChangeProposalStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.ReviewDecision;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.ChangeProposalMapper;
import com.company.project.module.familytree.repository.ChangeProposalRepository;
import com.company.project.module.familytree.repository.ChangeReviewRepository;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.repository.ModificationHistoryRepository;
import com.company.project.module.familytree.service.ChangeProposalService;
import com.company.project.module.familytree.service.FamilyMemberService;
import com.company.project.module.familytree.service.FamilyRelationshipService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.persistence.criteria.JoinType;
import jakarta.validation.Validator;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class ChangeProposalServiceImpl implements ChangeProposalService {
    private final FamilyTreeAuthorization auth;
    private final ClanAuthorization caller;
    private final FamilyTreeRepository trees;
    private final FamilyMemberRepository members;
    private final FamilyRelationshipRepository relationships;
    private final ChangeProposalRepository proposals;
    private final ChangeReviewRepository reviews;
    private final ModificationHistoryRepository histories;
    private final FamilyMemberService memberService;
    private final FamilyRelationshipService relationshipService;
    private final GenealogyAudit audit;
    private final ChangeProposalMapper mapper;
    private final ObjectMapper json;
    private final Validator validator;

    private FamilyMember member(Long treeId, Long id) {
        var member =
                members.findByIdAndFamilyTreeId(id, treeId)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
        auth.requireMemberRead(member);
        return member;
    }

    private <T> T parse(JsonNode payload, Class<T> type) {
        try {
            var strict =
                    json.copy()
                            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                            .enable(
                                    DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                                    DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS);
            T result = strict.treeToValue(payload, type);
            if (!validator.validate(result).isEmpty()) {
                throw new IllegalArgumentException();
            }
            return result;
        } catch (Exception ex) {
            throw new BadRequestException("Invalid proposal payload");
        }
    }

    @Override
    @Transactional
    public ProposalResponse propose(Long treeId, ProposalRequest request) {
        var tree =
                trees.findOneById(treeId)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", treeId));
        auth.requireRead(tree.getClan());
        JsonNode payload = request.getPayload();
        if (!payload.isObject() || payload.toString().length() > 32768) {
            throw new BadRequestException("Invalid proposal payload size");
        }
        var proposal =
                ChangeProposal.builder()
                        .familyTree(tree)
                        .proposer(caller.caller())
                        .title(VietnameseNameNormalizer.display(request.getTitle()))
                        .description(request.getDescription())
                        .action(request.getAction())
                        .targetId(request.getTargetId())
                        .payloadJson(payload.toString())
                        .status(ChangeProposalStatus.PENDING)
                        .build();
        switch (request.getAction()) {
            case PATCH_MEMBER -> {
                if (request.getTargetId() == null) {
                    throw new BadRequestException("targetId is required");
                }
                UpdateFamilyMemberRequest.fromJson(payload);
                proposal.setSubjectMember(member(treeId, request.getTargetId()));
            }
            case CREATE_RELATIONSHIP -> {
                if (request.getTargetId() != null || payload.has("status")) {
                    throw new BadRequestException(
                            "New relationship proposals cannot set targetId/status");
                }
                var data = parse(payload, CreateFamilyRelationshipRequest.class);
                proposal.setSubjectMember(member(treeId, data.getFromMemberId()));
                proposal.setOtherMember(member(treeId, data.getToMemberId()));
            }
            case PATCH_RELATIONSHIP -> {
                if (request.getTargetId() == null
                        || payload.has("status")
                        || payload.size() < 2
                        || !payload.has("expectedVersion")
                        || !payload.get("expectedVersion").isIntegralNumber()
                        || !payload.get("expectedVersion").canConvertToLong()
                        || payload.get("expectedVersion").asLong(-1) < 0) {
                    throw new BadRequestException("Provide targetId/version without status");
                }
                var existing = relationshipService.get(treeId, request.getTargetId());
                var merged = (ObjectNode) json.valueToTree(existing);
                merged.remove(List.of("id", "familyTreeId", "version", "warnings"));
                payload.fields()
                        .forEachRemaining(
                                f -> {
                                    if (!f.getKey().equals("expectedVersion")) {
                                        merged.set(f.getKey(), f.getValue());
                                    }
                                });
                var data = parse(merged, CreateFamilyRelationshipRequest.class);
                proposal.setTargetRelationship(
                        relationships
                                .findByIdAndFamilyTreeId(request.getTargetId(), treeId)
                                .orElseThrow());
                proposal.setSubjectMember(member(treeId, data.getFromMemberId()));
                proposal.setOtherMember(member(treeId, data.getToMemberId()));
            }
        }
        tree.setUpdatedAt(LocalDateTime.now());
        proposal = proposals.saveAndFlush(proposal);
        audit.record(tree, "PROPOSE", "PROPOSAL", proposal.getId(), null, proposal.getVersion());
        return mapper.response(proposal);
    }

    private ChangeProposal find(Long treeId, Long id) {
        return proposals
                .findByIdAndFamilyTreeId(id, treeId)
                .orElseThrow(() -> new ResourceNotFoundException("Proposal", id));
    }

    private void access(ChangeProposal p) {
        auth.requireRead(p.getFamilyTree().getClan());
        if (!auth.isOwner(p.getFamilyTree().getClan())
                && !p.getProposer().getId().equals(caller.callerId())) {
            throw new ResourceNotFoundException("Proposal", p.getId());
        }
        if (p.getSubjectMember() != null) {
            auth.requireMemberRead(p.getSubjectMember());
        }
        if (p.getOtherMember() != null) {
            auth.requireMemberRead(p.getOtherMember());
        }
        if (p.getTargetRelationship() != null) {
            relationshipService.get(p.getFamilyTree().getId(), p.getTargetRelationship().getId());
        }
    }

    @Override
    public ProposalResponse get(Long treeId, Long id) {
        var p = find(treeId, id);
        access(p);
        return mapper.response(p);
    }

    @Override
    public PageResponse<ProposalResponse> list(Long treeId, Pageable page) {
        var tree = auth.readTree(treeId);
        boolean owner = auth.isOwner(tree.getClan());
        Specification<ChangeProposal> scope =
                (r, q, cb) -> {
                    if (owner) {
                        return cb.equal(r.get("familyTree").get("id"), treeId);
                    }
                    var subject = r.join("subjectMember", JoinType.LEFT);
                    var other = r.join("otherMember", JoinType.LEFT);
                    var edge = r.join("targetRelationship", JoinType.LEFT);
                    var edgeFrom = edge.join("fromMember", JoinType.LEFT);
                    var edgeTo = edge.join("toMember", JoinType.LEFT);
                    return cb.and(
                            cb.equal(r.get("familyTree").get("id"), treeId),
                            cb.equal(r.get("proposer").get("id"), caller.callerId()),
                            cb.isNotNull(subject.get("id")),
                            cb.isFalse(subject.get("archived")),
                            cb.equal(subject.get("visibility"), GenealogyVisibility.MEMBERS_ONLY),
                            cb.or(
                                    cb.isNull(other.get("id")),
                                    cb.and(
                                            cb.isFalse(other.get("archived")),
                                            cb.equal(
                                                    other.get("visibility"),
                                                    GenealogyVisibility.MEMBERS_ONLY))),
                            cb.or(
                                    cb.isNull(edge.get("id")),
                                    cb.and(
                                            cb.equal(
                                                    edge.get("visibility"),
                                                    GenealogyVisibility.MEMBERS_ONLY),
                                            cb.equal(
                                                    edge.get("status"),
                                                    RelationshipStatus.ACCEPTED),
                                            cb.isFalse(edgeFrom.get("archived")),
                                            cb.isFalse(edgeTo.get("archived")),
                                            cb.equal(
                                                    edgeFrom.get("visibility"),
                                                    GenealogyVisibility.MEMBERS_ONLY),
                                            cb.equal(
                                                    edgeTo.get("visibility"),
                                                    GenealogyVisibility.MEMBERS_ONLY))));
                };
        return PageResponse.from(
                proposals
                        .findAll(scope, page)
                        .map(
                                p -> {
                                    var dto = mapper.response(p);
                                    return new ProposalResponse(
                                            dto.id(),
                                            dto.version(),
                                            dto.treeId(),
                                            dto.proposerId(),
                                            dto.action(),
                                            dto.targetId(),
                                            dto.title(),
                                            dto.description(),
                                            dto.status(),
                                            null);
                                }));
    }

    @Override
    @Transactional
    public ProposalResponse review(Long treeId, Long id, ProposalReviewRequest request) {
        var tree = auth.writeTree(treeId);
        var p = find(treeId, id);
        if (p.getVersion() != request.getExpectedVersion()) {
            conflict("VERSION_CONFLICT");
        }
        if (p.getStatus() != ChangeProposalStatus.PENDING) {
            conflict("PROPOSAL_NOT_PENDING");
        }
        if (request.getDecision() == ReviewDecision.APPROVED) {
            if (p.getAction() == null) {
                throw new BadRequestException("Legacy proposal requires explicit re-submission");
            }
            JsonNode payload;
            try {
                payload = json.readTree(p.getPayloadJson());
            } catch (Exception ex) {
                throw new BadRequestException("Invalid stored proposal");
            }
            switch (p.getAction()) {
                case PATCH_MEMBER -> {
                    member(treeId, p.getTargetId());
                    memberService.updateMember(
                            p.getTargetId(), UpdateFamilyMemberRequest.fromJson(payload));
                }
                case CREATE_RELATIONSHIP -> {
                    var data = parse(payload, CreateFamilyRelationshipRequest.class);
                    data.setStatus(RelationshipStatus.ACCEPTED);
                    relationshipService.create(treeId, data);
                }
                case PATCH_RELATIONSHIP ->
                        relationshipService.update(treeId, p.getTargetId(), payload);
            }
        }
        p.setStatus(
                request.getDecision() == ReviewDecision.APPROVED
                        ? ChangeProposalStatus.APPROVED
                        : request.getDecision() == ReviewDecision.REJECTED
                                ? ChangeProposalStatus.REJECTED
                                : ChangeProposalStatus.DRAFT);
        reviews.save(
                ChangeReview.builder()
                        .proposal(p)
                        .reviewer(caller.caller())
                        .decision(request.getDecision())
                        .comment(request.getComment().trim())
                        .finalProposalId(
                                request.getDecision() == ReviewDecision.REQUEST_CHANGES
                                        ? null
                                        : p.getId())
                        .build());
        tree.setUpdatedAt(LocalDateTime.now());
        proposals.flush();
        audit.record(
                tree,
                "REVIEW_" + request.getDecision(),
                "PROPOSAL",
                id,
                request.getExpectedVersion(),
                p.getVersion());
        return mapper.response(p);
    }

    @Override
    public PageResponse<GenealogyHistoryResponse> history(Long treeId, Pageable page) {
        var tree = auth.readTree(treeId);
        auth.requireWrite(tree.getClan());
        return PageResponse.from(histories.findByFamilyTreeId(treeId, page).map(mapper::history));
    }

    private void conflict(String code) {
        throw new GenealogyException(code, "Proposal cannot be applied", HttpStatus.CONFLICT);
    }
}
