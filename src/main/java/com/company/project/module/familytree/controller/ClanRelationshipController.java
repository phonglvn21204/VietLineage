package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.CreateFamilyRelationshipRequest;
import com.company.project.module.familytree.dto.response.FamilyRelationshipResponse;
import com.company.project.module.familytree.service.FamilyRelationshipService;
import com.fasterxml.jackson.databind.JsonNode;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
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
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/clans/{clanId}/relationships")
public class ClanRelationshipController {
    private final FamilyRelationshipService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FamilyRelationshipResponse> create(
            @PathVariable Long clanId, @Valid @RequestBody CreateFamilyRelationshipRequest data) {
        return ApiResponse.created(service.createInClan(clanId, data));
    }

    @PatchMapping("/{id}")
    public ApiResponse<FamilyRelationshipResponse> update(
            @PathVariable Long clanId, @PathVariable Long id, @RequestBody JsonNode body) {
        return ApiResponse.success(service.updateInClan(clanId, id, body));
    }

    @GetMapping("/{id}")
    public ApiResponse<FamilyRelationshipResponse> get(
            @PathVariable Long clanId, @PathVariable Long id) {
        return ApiResponse.success(service.getInClan(clanId, id));
    }

    @GetMapping
    public ApiResponse<PageResponse<FamilyRelationshipResponse>> list(
            @PathVariable Long clanId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(service.listInClan(clanId, PageRequest.of(page, size, Sort.by("id"))));
    }
}
