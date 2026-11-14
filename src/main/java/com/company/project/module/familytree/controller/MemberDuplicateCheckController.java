package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.dto.request.MemberDuplicateCheckRequest;
import com.company.project.module.familytree.dto.response.MemberDuplicateCheckResponse;
import com.company.project.module.familytree.service.MemberDuplicateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MemberDuplicateCheckController {
    private final MemberDuplicateService service;

    @PostMapping("/api/v1/family-trees/{treeId}/members/duplicate-check")
    public ApiResponse<MemberDuplicateCheckResponse> check(@PathVariable Long treeId,
            @Valid @RequestBody MemberDuplicateCheckRequest request) {
        return ApiResponse.success(service.check(treeId, request));
    }
}
