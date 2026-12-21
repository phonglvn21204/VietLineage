package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.dto.request.TreePresentationRequest;
import com.company.project.module.familytree.dto.response.TreePresentationResponse;
import com.company.project.module.familytree.service.TreePresentationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/family-trees/{treeId}/presentation")
public class TreePresentationController {
    private final TreePresentationService service;

    @GetMapping
    public ResponseEntity<ApiResponse<TreePresentationResponse>> read(
            @PathVariable Long treeId, @RequestParam(defaultValue = "appearance") String view) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(service.read(treeId, view)));
    }

    @PutMapping
    public ResponseEntity<ApiResponse<TreePresentationResponse>> save(
            @PathVariable Long treeId, @RequestParam(defaultValue = "appearance") String view,
            @Valid @RequestBody TreePresentationRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(service.save(treeId, view, request)));
    }
}
