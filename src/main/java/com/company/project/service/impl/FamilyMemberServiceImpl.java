package com.company.project.service.impl;

import com.company.project.dto.request.CreateFamilyMemberRequest;
import com.company.project.dto.response.FamilyMemberResponse;
import com.company.project.dto.response.PageResponse;
import com.company.project.entity.FamilyMember;
import com.company.project.entity.FamilyTree;
import com.company.project.entity.User;
import com.company.project.exception.ResourceNotFoundException;
import com.company.project.exception.ValidationException;
import com.company.project.mapper.FamilyMemberMapper;
import com.company.project.repository.FamilyMemberRepository;
import com.company.project.repository.FamilyTreeRepository;
import com.company.project.repository.UserRepository;
import com.company.project.service.FamilyMemberService;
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
class FamilyMemberServiceImpl implements FamilyMemberService {

    private final FamilyMemberRepository familyMemberRepository;
    private final FamilyTreeRepository familyTreeRepository;
    private final UserRepository userRepository;
    private final FamilyMemberMapper familyMemberMapper;

    @Override
    @Transactional
    @CacheEvict(value = "familyMembers", allEntries = true)
    public FamilyMemberResponse createMember(CreateFamilyMemberRequest request) {
        log.info("Creating family member {} in tree {}", request.getFullName(), request.getFamilyTreeId());
        FamilyTree tree = familyTreeRepository.findById(request.getFamilyTreeId())
                .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", request.getFamilyTreeId()));
        if (request.getDateOfBirth() != null && request.getDateOfDeath() != null
                && request.getDateOfDeath().isBefore(request.getDateOfBirth())) {
            throw new ValidationException("Date of death must be after date of birth");
        }
        FamilyMember member = familyMemberMapper.toEntity(request);
        member.setFamilyTree(tree);
        if (request.getUserId() != null) {
            User user = userRepository.findById(request.getUserId())
                    .orElseThrow(() -> new ResourceNotFoundException("User", request.getUserId()));
            member.setUser(user);
        }
        return familyMemberMapper.toResponse(familyMemberRepository.save(member));
    }

    @Override
    @Cacheable(value = "familyMembers", key = "#id")
    public FamilyMemberResponse getMemberById(Long id) {
        return familyMemberRepository.findById(id)
                .map(familyMemberMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
    }

    @Override
    public PageResponse<FamilyMemberResponse> getMembersByTree(Long familyTreeId, Pageable pageable) {
        if (!familyTreeRepository.existsById(familyTreeId)) {
            throw new ResourceNotFoundException("FamilyTree", familyTreeId);
        }
        return PageResponse.from(familyMemberRepository.findByFamilyTreeId(familyTreeId, pageable)
                .map(familyMemberMapper::toResponse));
    }

    @Override
    @Transactional
    @CacheEvict(value = "familyMembers", allEntries = true)
    public void deleteMember(Long id) {
        log.info("Deleting family member id={}", id);
        FamilyMember member = familyMemberRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
        familyMemberRepository.delete(member);
    }
}
