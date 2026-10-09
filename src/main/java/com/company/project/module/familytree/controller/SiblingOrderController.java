package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.SiblingOrderRequest;
import com.company.project.module.familytree.dto.response.SiblingOrderResponse;
import com.company.project.module.familytree.service.SiblingOrderService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/v1/family-trees/{treeId}/sibling-orders")
public class SiblingOrderController {
    private final SiblingOrderService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SiblingOrderResponse> create(
            @PathVariable Long treeId, @Valid @RequestBody SiblingOrderRequest request) {
        return ApiResponse.created(service.create(treeId, request));
    }

    @GetMapping
    public ApiResponse<PageResponse<SiblingOrderResponse>> list(
            @PathVariable Long treeId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(service.list(treeId, PageRequest.of(page, size, Sort.by("id"))));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable Long treeId,
            @PathVariable Long id,
            @RequestParam @Min(0) long expectedVersion) {
        service.delete(treeId, id, expectedVersion);
    }
}
