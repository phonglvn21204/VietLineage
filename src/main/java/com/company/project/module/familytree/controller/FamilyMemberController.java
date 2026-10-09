package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.request.UpdateFamilyMemberRequest;
import com.company.project.module.familytree.dto.response.FamilyMemberResponse;
import com.company.project.module.familytree.service.FamilyMemberService;
import com.fasterxml.jackson.databind.JsonNode;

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
@RequestMapping("/api/v1/family-members")
@RequiredArgsConstructor
@Slf4j
public class FamilyMemberController {
    private final FamilyMemberService familyMemberService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FamilyMemberResponse> create(
            @Valid @RequestBody CreateFamilyMemberRequest request) {
        return ApiResponse.created(familyMemberService.createMember(request));
    }

    @GetMapping("/{id}")
    public ApiResponse<FamilyMemberResponse> getById(@PathVariable Long id) {
        return ApiResponse.success(familyMemberService.getMemberById(id));
    }

    @GetMapping
    public ApiResponse<PageResponse<FamilyMemberResponse>> getByTree(
            @RequestParam Long familyTreeId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").descending());
        return ApiResponse.success(familyMemberService.getMembersByTree(familyTreeId, pageable));
    }

    @PatchMapping("/{id}")
    public ApiResponse<FamilyMemberResponse> update(
            @PathVariable Long id, @RequestBody JsonNode body) {
        return ApiResponse.success(
                familyMemberService.updateMember(id, UpdateFamilyMemberRequest.fromJson(body)));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        familyMemberService.deleteMember(id);
    }
}
