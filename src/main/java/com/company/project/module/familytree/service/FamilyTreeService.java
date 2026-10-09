package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.CreateFamilyTreeRequest;
import com.company.project.module.familytree.dto.request.TreeSettingsRequest;
import com.company.project.module.familytree.dto.response.FamilyTreeResponse;

import org.springframework.data.domain.Pageable;

public interface FamilyTreeService {
    FamilyTreeResponse createFamilyTree(CreateFamilyTreeRequest request);

    FamilyTreeResponse getFamilyTreeById(Long id);

    PageResponse<FamilyTreeResponse> getTreesByClan(Long clanId, Pageable pageable);

    void deleteFamilyTree(Long id);

    FamilyTreeResponse settings(Long id, TreeSettingsRequest request);
}
