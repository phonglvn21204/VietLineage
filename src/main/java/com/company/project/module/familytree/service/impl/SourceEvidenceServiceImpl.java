package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.EvidenceRequest;
import com.company.project.module.familytree.dto.request.EvidenceUploadRequest;
import com.company.project.module.familytree.dto.response.EvidenceFileResponse;
import com.company.project.module.familytree.dto.response.EvidenceResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.RelationshipEvidence;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.SourceEvidenceMapper;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.RelationshipEvidenceRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.familytree.service.SourceEvidenceService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class SourceEvidenceServiceImpl implements SourceEvidenceService {
    private final FamilyTreeAuthorization auth;
    private final ClanAuthorization caller;
    private final FamilyMemberRepository members;
    private final SourceEvidenceRepository sources;
    private final FamilyRelationshipRepository edges;
    private final RelationshipEvidenceRepository links;
    private final SourceEvidenceMapper mapper;
    private final EvidenceFileStorage files;

    private FamilyMember member(Long treeId, Long id) {
        return members.findByIdAndFamilyTreeId(id, treeId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
    }

    private SourceEvidence evidence(Long treeId, Long id) {
        var source =
                sources.findById(id)
                        .filter(e -> e.getFamilyMember().getFamilyTree().getId().equals(treeId))
                        .orElseThrow(() -> new ResourceNotFoundException("Evidence", id));
        auth.requireMemberRead(source.getFamilyMember());
        if (source.getVisibility() != GenealogyVisibility.MEMBERS_ONLY
                && !auth.isOwner(source.getFamilyMember().getFamilyTree().getClan())) {
            throw new ResourceNotFoundException("Evidence", id);
        }
        return source;
    }

    private void editable(SourceEvidence source) {
        if (source.getFamilyMember().isArchived()
                || source.getFamilyMember().getMergedInto() != null) {
            conflict("MEMBER_INACTIVE");
        }
    }

    private List<FamilyRelationship> validate(Long treeId, EvidenceRequest request) {
        request.setTitle(VietnameseNameNormalizer.display(request.getTitle()));
        if (request.getSourceUrl() != null && !request.getSourceUrl().isBlank()) {
            try {
                var uri = URI.create(request.getSourceUrl());
                if (!("http".equalsIgnoreCase(uri.getScheme())
                                || "https".equalsIgnoreCase(uri.getScheme()))
                        || uri.getHost() == null
                        || uri.getUserInfo() != null) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException ex) {
                throw new BadRequestException("Invalid source URL");
            }
        }
        if (new HashSet<>(request.getRelationshipIds()).size()
                != request.getRelationshipIds().size()) {
            throw new BadRequestException("Duplicate relationship attachment");
        }
        return request.getRelationshipIds().stream()
                .map(
                        id ->
                                edges.findByIdAndFamilyTreeId(id, treeId)
                                        .orElseThrow(
                                                () ->
                                                        new ResourceNotFoundException(
                                                                "Relationship", id)))
                .toList();
    }

    private void fields(SourceEvidence source, EvidenceRequest request) {
        source.setTitle(request.getTitle());
        source.setDescription(request.getDescription());
        source.setSourceType(request.getSourceType().trim());
        source.setSourceUrl(request.getSourceUrl());
        source.setVisibility(request.getVisibility());
        source.setCheckedBy(caller.caller());
        source.setUpdatedAt(LocalDateTime.now());
    }

    private void attach(SourceEvidence source, List<FamilyRelationship> relationships) {
        for (var edge : relationships) {
            links.save(RelationshipEvidence.builder().relationship(edge).evidence(source).build());
        }
    }

    @Override
    @Transactional
    public EvidenceResponse create(Long treeId, EvidenceRequest request) {
        var tree = auth.writeTree(treeId);
        var attached = validate(treeId, request);
        var source =
                SourceEvidence.builder()
                        .familyMember(member(treeId, request.getMemberId()))
                        .providedBy(caller.caller())
                        .build();
        editable(source);
        fields(source, request);
        source = sources.save(source);
        attach(source, attached);
        tree.setUpdatedAt(LocalDateTime.now());
        sources.flush();
        return response(source, true);
    }

    @Override
    @Transactional
    public EvidenceResponse update(Long treeId, Long id, EvidenceRequest request) {
        var tree = auth.writeTree(treeId);
        var source = evidence(treeId, id);
        editable(source);
        if (request.getExpectedVersion() == null) {
            throw new BadRequestException("expectedVersion is required");
        }
        version(source, request.getExpectedVersion());
        if (!source.getFamilyMember().getId().equals(request.getMemberId())) {
            throw new BadRequestException("Evidence cannot move to another profile");
        }
        var attached = validate(treeId, request);
        links.deleteByEvidenceId(id);
        links.flush();
        fields(source, request);
        attach(source, attached);
        tree.setUpdatedAt(LocalDateTime.now());
        sources.flush();
        return response(source, true);
    }

    @Override
    public EvidenceResponse get(Long treeId, Long id) {
        auth.readTree(treeId);
        var source = evidence(treeId, id);
        return response(source, auth.isOwner(source.getFamilyMember().getFamilyTree().getClan()));
    }

    @Override
    public PageResponse<EvidenceResponse> list(Long treeId, Long memberId, Pageable page) {
        var tree = auth.readTree(treeId);
        if (memberId != null) {
            auth.requireMemberRead(member(treeId, memberId));
        }
        boolean owner = auth.isOwner(tree.getClan());
        return PageResponse.from(
                sources.findAll(
                                (r, q, cb) ->
                                        cb.and(
                                                cb.equal(
                                                        r.get("familyMember")
                                                                .get("familyTree")
                                                                .get("id"),
                                                        treeId),
                                                memberId == null
                                                        ? cb.conjunction()
                                                        : cb.equal(
                                                                r.get("familyMember").get("id"),
                                                                memberId),
                                                owner
                                                        ? cb.conjunction()
                                                        : cb.and(
                                                                cb.isFalse(
                                                                        r.get("familyMember")
                                                                                .get("archived")),
                                                                cb.equal(
                                                                        r.get("familyMember")
                                                                                .get("visibility"),
                                                                        GenealogyVisibility
                                                                                .MEMBERS_ONLY),
                                                                cb.equal(
                                                                        r.get("visibility"),
                                                                        GenealogyVisibility
                                                                                .MEMBERS_ONLY))),
                                page)
                        .map(e -> response(e, owner)));
    }

    private EvidenceResponse response(SourceEvidence source, boolean owner) {
        var dto = mapper.response(source);
        var attached =
                links.findByEvidenceId(source.getId()).stream()
                        .map(RelationshipEvidence::getRelationship)
                        .filter(
                                e ->
                                        owner
                                                || e.getStatus() == RelationshipStatus.ACCEPTED
                                                        && e.getVisibility()
                                                                == GenealogyVisibility.MEMBERS_ONLY
                                                        && e.getFromMember().getVisibility()
                                                                == GenealogyVisibility.MEMBERS_ONLY
                                                        && e.getToMember().getVisibility()
                                                                == GenealogyVisibility.MEMBERS_ONLY
                                                        && !e.getFromMember().isArchived()
                                                        && !e.getToMember().isArchived())
                        .map(FamilyRelationship::getId)
                        .toList();
        return new EvidenceResponse(
                dto.id(),
                dto.version(),
                dto.memberId(),
                dto.title(),
                dto.description(),
                dto.sourceType(),
                dto.sourceUrl(),
                dto.visibility(),
                owner ? dto.providedById() : null,
                owner ? dto.checkedById() : null,
                source.getFileVerifiedAt() != null
                        ? "VERIFIED"
                        : source.getPrivateObjectKey() != null
                                ? "UPLOAD_ISSUED"
                                : source.getFileUrl() != null ? "LEGACY_UNVERIFIED" : "NONE",
                attached);
    }

    @Override
    @Transactional
    public EvidenceFileResponse upload(Long treeId, Long id, EvidenceUploadRequest request) {
        var tree = auth.writeTree(treeId);
        var source = evidence(treeId, id);
        editable(source);
        version(source, request.getExpectedVersion());
        if (source.getFileVerifiedAt() != null || source.getFileUrl() != null) {
            conflict("EVIDENCE_FILE_EXISTS");
        }
        if (source.getPrivateObjectKey() != null
                && (!Objects.equals(source.getFileSize(), request.getFileSize())
                        || !Objects.equals(
                                source.getFileContentType(), request.getContentType()))) {
            conflict("EVIDENCE_UPLOAD_METADATA_CHANGED");
        }
        if (source.getPrivateObjectKey() == null) {
            String extension =
                    Map.of(
                                    "application/pdf",
                                    "pdf",
                                    "image/jpeg",
                                    "jpg",
                                    "image/png",
                                    "png",
                                    "image/webp",
                                    "webp")
                            .get(request.getContentType());
            source.setPrivateObjectKey(
                    "evidence-pending/" + id + "/" + UUID.randomUUID() + "." + extension);
            source.setFileSize(request.getFileSize());
            source.setFileContentType(request.getContentType());
        }
        var signed =
                files.upload(
                        source.getPrivateObjectKey(),
                        source.getFileContentType(),
                        source.getFileSize());
        source.setUpdatedAt(LocalDateTime.now());
        tree.setUpdatedAt(LocalDateTime.now());
        sources.flush();
        return new EvidenceFileResponse(
                signed.url(),
                signed.httpMethod(),
                signed.expiresAt(),
                signed.requiredHeaders(),
                source.getVersion());
    }

    @Override
    @Transactional
    public EvidenceResponse verify(Long treeId, Long id, long expectedVersion) {
        var tree = auth.writeTree(treeId);
        var source = evidence(treeId, id);
        editable(source);
        version(source, expectedVersion);
        if (source.getPrivateObjectKey() == null) {
            conflict("EVIDENCE_UPLOAD_REQUIRED");
        }
        if (source.getFileVerifiedAt() != null) {
            conflict("EVIDENCE_ALREADY_VERIFIED");
        }
        source.setPrivateObjectKey(
                files.verify(
                        source.getPrivateObjectKey(),
                        source.getFileContentType(),
                        source.getFileSize()));
        source.setFileVerifiedAt(LocalDateTime.now());
        tree.setUpdatedAt(LocalDateTime.now());
        sources.flush();
        return response(source, true);
    }

    @Override
    public EvidenceFileResponse download(Long treeId, Long id) {
        auth.readTree(treeId);
        var source = evidence(treeId, id);
        if (source.getFamilyMember().isErasurePending()
                || source.getFamilyMember().isDirectIdentifiersRemoved()) {
            conflict("MEMBER_PRIVACY_HOLD");
        }
        if (source.getFileVerifiedAt() == null) {
            conflict("EVIDENCE_FILE_UNVERIFIED");
        }
        return files.download(source.getPrivateObjectKey());
    }

    private void version(SourceEvidence source, long version) {
        if (source.getVersion() != version) {
            conflict("VERSION_CONFLICT");
        }
    }

    private void conflict(String code) {
        throw new GenealogyException(
                code, "Evidence operation conflicts with current data", HttpStatus.CONFLICT);
    }
}
