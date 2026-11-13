package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.dto.request.AcceptTreeNavigationInvitationRequest;
import com.company.project.module.familytree.dto.request.CreateTreeNavigationInvitationRequest;
import com.company.project.module.familytree.dto.response.TreeNavigationGraphResponse;
import com.company.project.module.familytree.dto.response.TreeNavigationLinkResponse;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.service.FamilyGraphService;
import com.company.project.module.familytree.service.TreeNavigationLinkService;
import com.company.project.module.familytree.validator.RequestParameterAllowlist;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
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
@RequestMapping("/api/v1")
public class TreeNavigationLinkController {
    private final TreeNavigationLinkService links;
    private final FamilyGraphService graphs;

    @PostMapping("/clans/{clanId}/tree-navigation-links/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TreeNavigationLinkResponse> invite(@PathVariable @Positive Long clanId,
            @Valid @RequestBody CreateTreeNavigationInvitationRequest request) {
        return ApiResponse.created(links.invite(clanId, request.sourceMemberId(), request.label(),
                request.expiresInDays() == null ? 7 : request.expiresInDays()));
    }

    @GetMapping("/tree-navigation-links/invitations/code/{code}")
    public ResponseEntity<ApiResponse<TreeNavigationLinkResponse>> preview(@PathVariable String code) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(links.preview(code)));
    }

    @PostMapping("/clans/{clanId}/tree-navigation-links/invitations/accept")
    public ApiResponse<TreeNavigationLinkResponse> accept(@PathVariable @Positive Long clanId,
            @Valid @RequestBody AcceptTreeNavigationInvitationRequest request) {
        return ApiResponse.success(links.accept(clanId, request.code(), request.targetTreeId(),
                request.targetFocusMemberId()));
    }

    @GetMapping("/family-trees/{treeId}/navigation-links")
    public ResponseEntity<ApiResponse<List<TreeNavigationLinkResponse>>> links(@PathVariable @Positive Long treeId,
            @RequestParam List<Long> memberIds, @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(parameters, Set.of("memberIds"), "Unsupported navigation parameter");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(links.links(treeId, memberIds)));
    }

    @GetMapping("/clans/{clanId}/tree-navigation-links/received")
    public ResponseEntity<ApiResponse<List<TreeNavigationLinkResponse>>> received(@PathVariable @Positive Long clanId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(links.received(clanId)));
    }

    @GetMapping("/tree-navigation-links/{linkId}/graph")
    public ResponseEntity<ApiResponse<TreeNavigationGraphResponse>> graph(@PathVariable @Positive Long linkId,
            @RequestParam(defaultValue = "FAMILY") GraphDirection direction,
            @RequestParam(defaultValue = "3") @Min(0) @Max(20) int depth,
            @RequestParam(defaultValue = "500") @Min(1) @Max(1000) int maxNodes,
            @RequestParam(defaultValue = "1000") @Min(1) @Max(4000) int maxEdges,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(parameters, Set.of("direction", "depth", "maxNodes", "maxEdges"),
                "Unsupported navigation parameter");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(graphs.linkedGraph(linkId, direction, depth, maxNodes, maxEdges)));
    }

    @PostMapping("/clans/{clanId}/tree-navigation-links/{linkId}/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable @Positive Long clanId, @PathVariable @Positive Long linkId) {
        links.revoke(clanId, linkId);
    }
}
