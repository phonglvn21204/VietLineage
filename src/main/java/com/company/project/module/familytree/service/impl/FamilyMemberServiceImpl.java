package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.request.MemberNameRequest;
import com.company.project.module.familytree.dto.request.UpdateFamilyMemberRequest;
import com.company.project.module.familytree.dto.response.FamilyMemberResponse;
import com.company.project.module.familytree.dto.response.MemberNameResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.FamilyMemberMapper;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.service.FamilyMemberService;
import com.company.project.module.familytree.support.FamilyRelationshipValidator;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.familytree.support.MemberProfileValidator;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class FamilyMemberServiceImpl implements FamilyMemberService {

    private final FamilyMemberRepository familyMemberRepository;
    private final MemberNameRepository names;
    private final MemberProfileValidator profileValidator;
    private final FamilyRelationshipValidator relationshipValidator;
    private final ObjectMapper objectMapper;
    private final FamilyMemberMapper familyMemberMapper;
    private final FamilyTreeAuthorization authorization;
    private final GenealogyAudit audit;
    private final EntityManager entityManager;

    @Override
    @Transactional
    public FamilyMemberResponse createMember(CreateFamilyMemberRequest request) {
        log.info("Creating family member in tree={}", request.getFamilyTreeId());
        FamilyTree tree = authorization.writeTree(request.getFamilyTreeId());
        if (request.getUserId() != null) {
            throw new BadRequestException(
                    "Account links require the separate confirmation workflow");
        }
        profileValidator.validate(request);
        FamilyMember member = familyMemberMapper.toEntity(request);
        member.setFamilyTree(tree);
        member.setNormalizedName(VietnameseNameNormalizer.search(request.getFullName()));
        member = familyMemberRepository.save(member);
        if (!request.getNames().isEmpty()) {
            replaceNames(member, request.getNames());
        }
        tree.setUpdatedAt(LocalDateTime.now());
        audit.record(tree, "CREATE", "MEMBER", member.getId(), null, member.getVersion());
        return response(member);
    }

    @Override
    public FamilyMemberResponse getMemberById(Long id) {
        FamilyMember member =
                familyMemberRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
        authorization.requireMemberRead(member);
        return response(member);
    }

    @Override
    public PageResponse<FamilyMemberResponse> getMembersByTree(
            Long familyTreeId, Pageable pageable) {
        FamilyTree tree = authorization.readTree(familyTreeId);
        boolean owner = authorization.isOwner(tree.getClan());
        Specification<FamilyMember> visible =
                (root, query, cb) ->
                        cb.and(
                                cb.equal(root.get("familyTree").get("id"), familyTreeId),
                                cb.isFalse(root.get("archived")),
                                owner
                                        ? cb.conjunction()
                                        : cb.equal(
                                                root.get("visibility"),
                                                GenealogyVisibility.MEMBERS_ONLY));
        return PageResponse.from(
                familyMemberRepository.findAll(visible, pageable).map(this::response));
    }

    @Override
    @Transactional
    public void deleteMember(Long id) {
        log.info("Deleting family member id={}", id);
        Long treeId =
                familyMemberRepository
                        .findTreeId(id)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
        FamilyTree tree = authorization.writeTree(treeId);
        FamilyMember member =
                familyMemberRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
        tree.setUpdatedAt(LocalDateTime.now());
        if (!member.getNames().isEmpty()
                || !member.getEvidences().isEmpty()
                || !member.getOutgoingRelationships().isEmpty()
                || !member.getIncomingRelationships().isEmpty()
                || !member.getSourceSuggestions().isEmpty()
                || !member.getDuplicateSuggestions().isEmpty()
                || !member.getRelatedEvents().isEmpty()
                || !member.getMediaAssets().isEmpty()) {
            throw new GenealogyException(
                    "MEMBER_IN_USE", "Family member is referenced", HttpStatus.CONFLICT);
        }
        try {
            familyMemberRepository.delete(member);
            familyMemberRepository.flush();
            audit.record(tree, "DELETE", "MEMBER", id, member.getVersion(), null);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getMostSpecificCause() instanceof SQLException sql
                    && ("23503".equals(sql.getSQLState()) || "23506".equals(sql.getSQLState()))) {
                throw new GenealogyException(
                        "MEMBER_IN_USE", "Family member is referenced", HttpStatus.CONFLICT);
            }
            throw ex;
        }
    }

    @Override
    @Transactional
    public FamilyMemberResponse updateMember(Long id, UpdateFamilyMemberRequest request) {
        Long treeId =
                familyMemberRepository
                        .findTreeId(id)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
        FamilyTree tree = authorization.writeTree(treeId);
        FamilyMember member =
                familyMemberRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
        if (member.isArchived() || member.getMergedInto() != null) {
            throw new GenealogyException(
                    "MEMBER_ARCHIVED", "Restore the member before editing", HttpStatus.CONFLICT);
        }
        if (member.getVersion() != request.expectedVersion()) {
            throw new GenealogyException(
                    "VERSION_CONFLICT", "Profile has changed", HttpStatus.CONFLICT);
        }
        CreateFamilyMemberRequest current = new CreateFamilyMemberRequest();
        current.setFamilyTreeId(treeId);
        current.setFullName(member.getFullName());
        current.setGender(member.getGender());
        current.setBirthDate(member.getBirthDate());
        current.setDeathDate(member.getDeathDate());
        current.setDeathAnniversary(member.getDeathAnniversary());
        current.setDateOfBirth(member.getDateOfBirth());
        current.setDateOfDeath(member.getDateOfDeath());
        current.setLifeStatus(member.getLifeStatus());
        current.setUnknownName(member.isUnknownName());
        current.setVisibility(member.getVisibility());
        current.setBiography(member.getBiography());
        current.setHometown(member.getHometown());
        current.setAvatarUrl(member.getAvatarUrl());
        current.setGenerationLevel(member.getGenerationLevel());
        ObjectNode merged = objectMapper.valueToTree(current);
        request.fields()
                .fields()
                .forEachRemaining(
                        f -> {
                            if (!f.getKey().equals("expectedVersion")) {
                                merged.set(f.getKey(), f.getValue());
                            }
                        });
        for (String prefix : new String[] {"Birth", "Death"}) {
            String structured = prefix.toLowerCase() + "Date", legacy = "dateOf" + prefix;
            if (request.fields().has(structured) && !request.fields().has(legacy)) {
                merged.putNull(legacy);
            }
            if (request.fields().has(legacy) && !request.fields().has(structured)) {
                merged.putNull(structured);
            }
        }
        CreateFamilyMemberRequest changed;
        try {
            ObjectMapper strict =
                    objectMapper
                            .copy()
                            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                            .enable(
                                    DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                                    DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
            changed = strict.treeToValue(merged, CreateFamilyMemberRequest.class);
        } catch (Exception ex) {
            throw new BadRequestException("Invalid profile field value");
        }
        profileValidator.validate(changed);
        // Replace aliases before touching the profile: repository queries may auto-flush dirty
        // entities.
        if (request.fields().has("names")) {
            replaceNames(member, changed.getNames());
        }
        member.setFullName(changed.getFullName());
        member.setNormalizedName(VietnameseNameNormalizer.search(changed.getFullName()));
        member.setGender(changed.getGender());
        member.setBirthDate(changed.getBirthDate());
        member.setDeathDate(changed.getDeathDate());
        member.setDeathAnniversary(changed.getDeathAnniversary());
        member.setDateOfBirth(changed.getDateOfBirth());
        member.setDateOfDeath(changed.getDateOfDeath());
        member.setLifeStatus(changed.getLifeStatus());
        member.setUnknownName(changed.isUnknownName());
        member.setVisibility(changed.getVisibility());
        member.setBiography(changed.getBiography());
        member.setHometown(changed.getHometown());
        member.setAvatarUrl(changed.getAvatarUrl());
        member.setGenerationLevel(changed.getGenerationLevel());
        member.setUpdatedAt(LocalDateTime.now());
        tree.setUpdatedAt(LocalDateTime.now());
        relationshipValidator.validateMemberDates(member);
        familyMemberRepository.flush();
        // Alias-only or same-value edits can leave the profile clean when timestamps coincide.
        if (member.getVersion() == request.expectedVersion()) {
            entityManager.lock(member, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        }
        audit.record(tree, "UPDATE", "MEMBER", id, request.expectedVersion(), member.getVersion());
        return response(member);
    }

    private void replaceNames(FamilyMember member, List<MemberNameRequest> requests) {
        names.deleteByMemberId(member.getId());
        names.flush();
        member.getNames().clear();
        for (MemberNameRequest data : requests) {
            MemberName name =
                    MemberName.builder()
                            .member(member)
                            .value(data.getValue())
                            .normalizedValue(VietnameseNameNormalizer.search(data.getValue()))
                            .nameType(data.getNameType())
                            .visibility(data.getVisibility())
                            .sourceNote(data.getSourceNote())
                            .build();
            member.getNames().add(names.save(name));
        }
    }

    private FamilyMemberResponse response(FamilyMember member) {
        FamilyMemberResponse dto = familyMemberMapper.toResponse(member);
        boolean owner = authorization.isOwner(member.getFamilyTree().getClan());
        dto.setNames(
                member.getNames().stream()
                        .filter(n -> owner || n.getVisibility() == GenealogyVisibility.MEMBERS_ONLY)
                        .map(
                                n ->
                                        new MemberNameResponse(
                                                n.getId(),
                                                n.getValue(),
                                                n.getNameType(),
                                                n.getVisibility(),
                                                owner ? n.getSourceNote() : null))
                        .toList());
        dto.setLunarConversionStatus("NOT_CONVERTED");
        return dto;
    }
}
