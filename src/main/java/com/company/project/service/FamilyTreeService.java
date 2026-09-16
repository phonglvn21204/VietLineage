package com.company.project.service;

import com.company.project.dto.request.CreateFamilyTreeRequest;
import com.company.project.dto.response.FamilyTreeResponse;
import com.company.project.dto.response.PageResponse;
import org.springframework.data.domain.Pageable;

public interface FamilyTreeService {
    FamilyTreeResponse createFamilyTree(CreateFamilyTreeRequest request);
    FamilyTreeResponse getFamilyTreeById(Long id);
    PageResponse<FamilyTreeResponse> getTreesByClan(Long clanId, Pageable pageable);
    void deleteFamilyTree(Long id);
}
