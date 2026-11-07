package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.AcceptGenealogyLinkInvitationRequest;
import com.company.project.module.familytree.dto.request.CreateGenealogyLinkInvitationRequest;
import com.company.project.module.familytree.dto.response.GenealogyLinkInvitationPreviewResponse;
import com.company.project.module.familytree.dto.response.GenealogyLinkInvitationResponse;
import com.company.project.module.familytree.enums.GenealogyLinkInvitationStatus;
import com.company.project.module.familytree.service.GenealogyLinkInvitationService;
import com.company.project.module.familytree.validator.RequestParameterAllowlist;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Validated
public class GenealogyLinkInvitationController {

    private final GenealogyLinkInvitationService service;

    @PostMapping("/api/v1/clans/{clanId}/genealogy-link-invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<GenealogyLinkInvitationResponse> create(
            @PathVariable @Positive Long clanId,
            @Valid @RequestBody CreateGenealogyLinkInvitationRequest request) {
        return ApiResponse.created(service.create(clanId, request));
    }

    @GetMapping("/api/v1/genealogy-link-invitations/code/{code}")
    public ApiResponse<GenealogyLinkInvitationPreviewResponse> previewByCode(
            @PathVariable @NotBlank String code) {
        return ApiResponse.success(service.preview(code));
    }

    @GetMapping("/api/v1/clans/{clanId}/genealogy-link-invitations/preview")
    public ApiResponse<GenealogyLinkInvitationPreviewResponse> previewInClan(
            @PathVariable @Positive Long clanId,
            @RequestParam @NotBlank String code) {
        return ApiResponse.success(service.preview(code));
    }

    @PostMapping("/api/v1/clans/{clanId}/genealogy-link-invitations/accept")
    public ApiResponse<GenealogyLinkInvitationResponse> accept(
            @PathVariable @Positive Long clanId,
            @Valid @RequestBody AcceptGenealogyLinkInvitationRequest request) {
        return ApiResponse.success(service.accept(clanId, request));
    }

    @PostMapping("/api/v1/clans/{clanId}/genealogy-link-invitations/{id}/cancel")
    public ApiResponse<GenealogyLinkInvitationResponse> cancel(
            @PathVariable @Positive Long clanId,
            @PathVariable @Positive Long id) {
        return ApiResponse.success(service.cancel(clanId, id));
    }

    @GetMapping("/api/v1/clans/{clanId}/genealogy-link-invitations/{id}")
    public ApiResponse<GenealogyLinkInvitationResponse> get(
            @PathVariable @Positive Long clanId,
            @PathVariable @Positive Long id) {
        return ApiResponse.success(service.get(clanId, id));
    }

    @GetMapping("/api/v1/clans/{clanId}/genealogy-link-invitations")
    public ApiResponse<PageResponse<GenealogyLinkInvitationResponse>> list(
            @PathVariable @Positive Long clanId,
            @RequestParam(required = false) GenealogyLinkInvitationStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(
                parameters, Set.of("status", "page", "size"), "Unsupported request parameter");
        return ApiResponse.success(service.list(clanId, status, page, size));
    }
}
