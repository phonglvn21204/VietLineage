package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.CreateGenealogyLinkRequest;
import com.company.project.module.familytree.dto.request.GenealogyLinkDecisionRequest;
import com.company.project.module.familytree.dto.response.GenealogyLinkResponse;
import com.company.project.module.familytree.enums.GenealogyLinkStatus;
import com.company.project.module.familytree.service.GenealogyLinkService;
import com.company.project.module.familytree.validator.RequestParameterAllowlist;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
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
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/clans/{clanId}/genealogy-link-requests")
public class GenealogyLinkController {
    private final GenealogyLinkService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<GenealogyLinkResponse> propose(
            @PathVariable @Positive Long clanId,
            @Valid @RequestBody CreateGenealogyLinkRequest request) {
        return ApiResponse.created(service.propose(clanId, request));
    }

    @GetMapping
    public ApiResponse<PageResponse<GenealogyLinkResponse>> list(
            @PathVariable @Positive Long clanId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) GenealogyLinkStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(
                parameters, Set.of("type", "status", "page", "size"), "Unsupported request parameter");
        return ApiResponse.success(service.list(clanId, type, status, page, size));
    }

    @GetMapping("/{requestId}")
    public ApiResponse<GenealogyLinkResponse> get(
            @PathVariable @Positive Long clanId,
            @PathVariable @Positive Long requestId) {
        return ApiResponse.success(service.get(clanId, requestId));
    }

    @PostMapping("/{requestId}/decision")
    public ApiResponse<GenealogyLinkResponse> decide(
            @PathVariable @Positive Long clanId,
            @PathVariable @Positive Long requestId,
            @Valid @RequestBody GenealogyLinkDecisionRequest request) {
        return ApiResponse.success(service.decide(clanId, requestId, request));
    }

    @PostMapping("/{requestId}/cancel")
    public ApiResponse<GenealogyLinkResponse> cancel(
            @PathVariable @Positive Long clanId,
            @PathVariable @Positive Long requestId) {
        return ApiResponse.success(service.cancel(clanId, requestId));
    }

    @DeleteMapping("/{requestId}/sharing-grant")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeSharingGrant(
            @PathVariable @Positive Long clanId,
            @PathVariable @Positive Long requestId) {
        service.revokeSharingGrant(clanId, requestId);
    }
}
