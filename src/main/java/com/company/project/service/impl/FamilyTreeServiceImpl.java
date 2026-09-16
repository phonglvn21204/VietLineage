package com.company.project.service.impl;

import com.company.project.dto.request.CreateFamilyTreeRequest;
import com.company.project.dto.response.FamilyTreeResponse;
import com.company.project.dto.response.PageResponse;
import com.company.project.entity.Clan;
import com.company.project.entity.FamilyTree;
import com.company.project.exception.ResourceNotFoundException;
import com.company.project.mapper.FamilyTreeMapper;
import com.company.project.repository.ClanRepository;
import com.company.project.repository.FamilyTreeRepository;
import com.company.project.service.FamilyTreeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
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
    @CacheEvict(value = "familyTrees", allEntries = true)
    public FamilyTreeResponse createFamilyTree(CreateFamilyTreeRequest request) {
        log.info("Creating family tree name={} for clan {}", request.getName(), request.getClanId());
        Clan clan = clanRepository.findById(request.getClanId())
                .orElseThrow(() -> new ResourceNotFoundException("Clan", request.getClanId()));
        FamilyTree tree = familyTreeMapper.toEntity(request);
        tree.setClan(clan);
        return familyTreeMapper.toResponse(familyTreeRepository.save(tree));
    }

    @Override
    @Cacheable(value = "familyTrees", key = "#id")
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
    @CacheEvict(value = "familyTrees", allEntries = true)
    public void deleteFamilyTree(Long id) {
        log.info("Deleting family tree id={}", id);
        FamilyTree tree = familyTreeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", id));
        familyTreeRepository.delete(tree);
    }
}
