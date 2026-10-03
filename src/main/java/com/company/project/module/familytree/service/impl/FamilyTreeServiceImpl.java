package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.familytree.dto.request.CreateFamilyTreeRequest;
import com.company.project.module.familytree.dto.response.FamilyTreeResponse;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.mapper.FamilyTreeMapper;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.service.FamilyTreeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class FamilyTreeServiceImpl implements FamilyTreeService {

    private final FamilyTreeRepository familyTreeRepository;
    private final ClanRepository clanRepository;
    private final FamilyTreeMapper familyTreeMapper;

    @Override
    @Transactional
    public FamilyTreeResponse createFamilyTree(CreateFamilyTreeRequest request) {
        log.info("Creating family tree name={} for clan {}", request.getName(), request.getClanId());
        Clan clan = clanRepository.findById(request.getClanId())
                .orElseThrow(() -> new ResourceNotFoundException("Clan", request.getClanId()));
        FamilyTree tree = familyTreeMapper.toEntity(request);
        tree.setClan(clan);
        return familyTreeMapper.toResponse(familyTreeRepository.save(tree));
    }

    @Override
    public FamilyTreeResponse getFamilyTreeById(Long id) {
        return familyTreeRepository.findById(id)
                .map(familyTreeMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", id));
    }

    @Override
    public PageResponse<FamilyTreeResponse> getTreesByClan(Long clanId, Pageable pageable) {
        if (!clanRepository.existsById(clanId)) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
        return PageResponse.from(familyTreeRepository.findByClanId(clanId, pageable)
                .map(familyTreeMapper::toResponse));
    }

    @Override
    @Transactional
    public void deleteFamilyTree(Long id) {
        log.info("Deleting family tree id={}", id);
        FamilyTree tree = familyTreeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", id));
        familyTreeRepository.delete(tree);
    }
}

