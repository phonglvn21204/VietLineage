package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.ValidationException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.response.FamilyMemberResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.mapper.FamilyMemberMapper;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.service.FamilyMemberService;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
    public void deleteMember(Long id) {
        log.info("Deleting family member id={}", id);
        FamilyMember member = familyMemberRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
        familyMemberRepository.delete(member);
    }
}

