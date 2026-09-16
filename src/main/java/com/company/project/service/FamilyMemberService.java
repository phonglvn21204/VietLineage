package com.company.project.service;

import com.company.project.dto.request.CreateFamilyMemberRequest;
import com.company.project.dto.response.FamilyMemberResponse;
import com.company.project.dto.response.PageResponse;
import org.springframework.data.domain.Pageable;

public interface FamilyMemberService {
    FamilyMemberResponse createMember(CreateFamilyMemberRequest request);
    FamilyMemberResponse getMemberById(Long id);
    PageResponse<FamilyMemberResponse> getMembersByTree(Long familyTreeId, Pageable pageable);
    void deleteMember(Long id);
}
