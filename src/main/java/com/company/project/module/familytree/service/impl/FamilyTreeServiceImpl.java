package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.DatabaseConstraints;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.familytree.dto.request.CreateFamilyTreeRequest;
import com.company.project.module.familytree.dto.request.TreeSettingsRequest;
import com.company.project.module.familytree.dto.response.FamilyTreeResponse;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.FamilyTreeMapper;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.service.FamilyTreeService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.subscription.service.SubscriptionEntitlementService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class FamilyTreeServiceImpl implements FamilyTreeService {

    private final FamilyTreeRepository familyTreeRepository;
    private final ClanRepository clanRepository;
    private final FamilyTreeMapper familyTreeMapper;
    private final FamilyTreeAuthorization authorization;
    private final SubscriptionEntitlementService entitlements;

    @Override
    @Transactional
    public FamilyTreeResponse createFamilyTree(CreateFamilyTreeRequest request) {
        log.info("Creating family tree for clan={}", request.getClanId());
        Clan clan =
                clanRepository
                        .findById(request.getClanId())
                        .orElseThrow(
                                () -> new ResourceNotFoundException("Clan", request.getClanId()));
        authorization.requireWrite(clan);
        entitlements.requireTreeSlot(clan.getId());
        FamilyTree tree = familyTreeMapper.toEntity(request);
        tree.setClan(clan);
        return familyTreeMapper.toResponse(familyTreeRepository.save(tree));
    }

    @Override
    public FamilyTreeResponse getFamilyTreeById(Long id) {
        return familyTreeMapper.toResponse(authorization.readTree(id));
    }

    @Override
    public PageResponse<FamilyTreeResponse> getTreesByClan(Long clanId, Pageable pageable) {
        Clan clan =
                clanRepository
                        .findById(clanId)
                        .orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        authorization.requireRead(clan);
        return PageResponse.from(
                familyTreeRepository
                        .findByClanId(clanId, pageable)
                        .map(familyTreeMapper::toResponse));
    }

    @Override
    @Transactional
    public FamilyTreeResponse settings(Long id, TreeSettingsRequest request) {
        var tree = authorization.lockTreeForWrite(id);
        if (tree.getVersion() != request.getExpectedVersion()) {
            throw new GenealogyException(
                    "VERSION_CONFLICT", "Tree has changed", HttpStatus.CONFLICT);
        }
        if (request.getKinshipPolicy() != null) {
            tree.setKinshipPolicy(request.getKinshipPolicy());
        }
        if (request.getKinshipVocabulary() != null) {
            tree.setKinshipVocabulary(request.getKinshipVocabulary());
        }
        if (request.getKinshipJuniorAddress() != null) {
            tree.setKinshipJuniorAddress(request.getKinshipJuniorAddress());
        }
        if (request.getKinshipTermOverrides() != null) {
            tree.getKinshipTermOverrides().clear();
            tree.getKinshipTermOverrides().putAll(request.getKinshipTermOverrides());
        }
        if (request.getAnniversaryLeapPolicy() != null) {
            tree.setAnniversaryLeapPolicy(request.getAnniversaryLeapPolicy());
        }
        if (request.getAnniversaryDay30Policy() != null) {
            tree.setAnniversaryDay30Policy(request.getAnniversaryDay30Policy());
        }
        tree.setUpdatedAt(LocalDateTime.now());
        familyTreeRepository.flush();
        return familyTreeMapper.toResponse(tree);
    }

    @Override
    @Transactional
    public void deleteFamilyTree(Long id) {
        log.info("Deleting family tree id={}", id);
        FamilyTree tree = authorization.lockTreeForWrite(id);
        if (!tree.getMembers().isEmpty()
                || !tree.getProposals().isEmpty()
                || !tree.getHistories().isEmpty()) {
            throw new GenealogyException(
                    "TREE_IN_USE", "Family tree is referenced", HttpStatus.CONFLICT);
        }
        try {
            familyTreeRepository.delete(tree);
            familyTreeRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraints.isForeignKeyViolation(ex)) {
                throw new GenealogyException(
                        "TREE_IN_USE", "Family tree is referenced", HttpStatus.CONFLICT);
            }
            throw ex;
        }
    }
}
