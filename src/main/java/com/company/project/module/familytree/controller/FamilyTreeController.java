package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.CreateFamilyTreeRequest;
import com.company.project.module.familytree.dto.request.TreeSettingsRequest;
import com.company.project.module.familytree.dto.response.FamilyTreeResponse;
import com.company.project.module.familytree.service.FamilyTreeService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/family-trees")
@RequiredArgsConstructor
@Slf4j
public class FamilyTreeController {
    private final FamilyTreeService familyTreeService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FamilyTreeResponse> create(
            @Valid @RequestBody CreateFamilyTreeRequest request) {
        return ApiResponse.success(familyTreeService.createFamilyTree(request));
    }

    @GetMapping("/{id}")
    public ApiResponse<FamilyTreeResponse> getById(@PathVariable Long id) {
        return ApiResponse.success(familyTreeService.getFamilyTreeById(id));
    }

    @GetMapping
    public ApiResponse<PageResponse<FamilyTreeResponse>> getByClan(
            @RequestParam Long clanId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").descending());
        return ApiResponse.success(familyTreeService.getTreesByClan(clanId, pageable));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        familyTreeService.deleteFamilyTree(id);
    }

    @PatchMapping("/{id}/settings")
    public ApiResponse<FamilyTreeResponse> settings(
            @PathVariable Long id, @Valid @RequestBody TreeSettingsRequest request) {
        return ApiResponse.success(familyTreeService.settings(id, request));
    }
}
