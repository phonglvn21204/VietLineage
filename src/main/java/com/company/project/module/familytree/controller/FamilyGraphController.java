package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.dto.response.FamilyGraphResponse;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.service.FamilyGraphService;
import com.company.project.module.familytree.validator.RequestParameterAllowlist;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lombok.RequiredArgsConstructor;

import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/family-trees/{treeId}")
public class FamilyGraphController {
    private final FamilyGraphService service;

    @GetMapping("/graph")
    public ApiResponse<FamilyGraphResponse> graph(
            @PathVariable Long treeId,
            @RequestParam(required = false) Long focusMemberId,
            @RequestParam(defaultValue = "FAMILY") GraphDirection direction,
            @RequestParam(defaultValue = "3") @Min(0) @Max(20) int depth,
            @RequestParam(defaultValue = "500") @Min(1) @Max(1000) int maxNodes,
            @RequestParam(defaultValue = "1000") @Min(1) @Max(4000) int maxEdges,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(
                parameters,
                Set.of(
                        "focusMemberId",
                        "direction",
                        "depth",
                        "maxNodes",
                        "maxEdges",
                        "includeArchived"),
                "Unsupported graph parameter");
        return ApiResponse.success(
                service.graph(
                        treeId,
                        focusMemberId,
                        direction,
                        depth,
                        maxNodes,
                        maxEdges,
                        includeArchived));
    }
}
