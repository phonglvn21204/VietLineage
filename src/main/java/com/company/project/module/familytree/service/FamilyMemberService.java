package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.request.UpdateFamilyMemberRequest;
import com.company.project.module.familytree.dto.response.FamilyMemberResponse;

import org.springframework.data.domain.Pageable;

public interface FamilyMemberService {
    FamilyMemberResponse createMember(CreateFamilyMemberRequest request);

    FamilyMemberResponse getMemberById(Long id);

    PageResponse<FamilyMemberResponse> getMembersByTree(Long familyTreeId, Pageable pageable);

    FamilyMemberResponse updateMember(Long id, UpdateFamilyMemberRequest request);

    void deleteMember(Long id);
}
