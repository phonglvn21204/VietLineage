package com.company.project.module.familytree.controller;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.response.DuplicateReviewPreviewResponse;
import com.company.project.module.familytree.dto.response.DuplicateReviewResponse;
import com.company.project.module.familytree.enums.DuplicateStatus;
import com.company.project.module.familytree.service.DuplicateReviewService;
import com.company.project.module.familytree.support.DuplicateReviewInput;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.Set;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/v1/family-trees/{treeId}/duplicate-reviews")
public class DuplicateReviewController {
    private final DuplicateReviewService service;
    private final DuplicateReviewInput input;

    @GetMapping("/preview")
    public ApiResponse<DuplicateReviewPreviewResponse> preview(
            @PathVariable @Min(1) Long treeId, @RequestParam @Min(1) Long memberAId,
            @RequestParam @Min(1) Long memberBId, @RequestParam MultiValueMap<String, String> parameters) {
        parameters(parameters, Set.of("memberAId", "memberBId"));
        return ApiResponse.success(service.preview(treeId, memberAId, memberBId));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<DuplicateReviewResponse>> decide(
            @PathVariable @Min(1) Long treeId, @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> parameters) {
        parameters(parameters, Set.of());
        var result = service.decide(treeId, input.read(raw));
        return result.created() ? ResponseEntity.status(201).body(ApiResponse.created(result.review()))
                : ResponseEntity.ok(ApiResponse.success(result.review()));
    }

    @GetMapping
    public ApiResponse<PageResponse<DuplicateReviewResponse>> list(
            @PathVariable @Min(1) Long treeId, @RequestParam(required = false) DuplicateStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam MultiValueMap<String, String> parameters) {
        parameters(parameters, Set.of("status", "page", "size"));
        return ApiResponse.success(service.list(treeId, status, page, size));
    }

    private static void parameters(MultiValueMap<String, String> parameters, Set<String> allowed) {
        if (!allowed.containsAll(parameters.keySet()) || parameters.values().stream().anyMatch(v -> v.size() != 1)) {
            throw new BadRequestException("Unsupported duplicate review parameter");
        }
    }
}

