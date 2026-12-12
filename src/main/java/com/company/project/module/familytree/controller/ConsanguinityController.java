package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.response.ConsanguinityAssessmentResponse;
import com.company.project.module.familytree.service.FamilyGraphService;
import com.company.project.module.familytree.support.kinship.VietnamConsanguinityChecker;
import com.company.project.module.familytree.validator.RequestParameterAllowlist;
import jakarta.validation.constraints.Positive;
import java.util.Map;
import java.util.HashMap;
import com.company.project.module.familytree.enums.Gender;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/family-trees/{treeId}/consanguinity")
public class ConsanguinityController {
    private final FamilyGraphService graphs;
    private final VietnamConsanguinityChecker checker;

    @GetMapping
    public ApiResponse<ConsanguinityAssessmentResponse> assess(
            @PathVariable Long treeId,
            @RequestParam @Positive Long fromMemberId,
            @RequestParam @Positive Long toMemberId,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(parameters,
                Set.of("fromMemberId", "toMemberId", "includeArchived"),
                "Unsupported consanguinity parameter");
        if (fromMemberId.equals(toMemberId)) {
            throw new BadRequestException("Choose two different people");
        }
        var graph = graphs.snapshot(treeId, includeArchived, Set.of(fromMemberId, toMemberId));
        Map<Long, Gender> genders = new HashMap<>();
        graph.nodes().forEach((id, node) -> genders.put(id, node.gender()));
        var result = checker.assess(graph.edges(), genders, fromMemberId, toMemberId, graph.limitReached());
        return ApiResponse.success(new ConsanguinityAssessmentResponse(treeId, graph.version(),
                fromMemberId, toMemberId, result.status(), result.commonAncestorId(),
                result.fromPath(), result.toPath(), result.limitReached()));
    }
}
