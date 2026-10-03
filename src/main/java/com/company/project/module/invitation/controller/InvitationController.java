package com.company.project.module.invitation.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.invitation.dto.request.CreateInvitationRequest;
import com.company.project.module.invitation.dto.response.InvitationResponse;
import com.company.project.module.invitation.enums.InvitationStatus;
import com.company.project.module.invitation.service.InvitationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/invitations")
@RequiredArgsConstructor
@Slf4j
public class InvitationController {
    private final InvitationService invitationService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<InvitationResponse> create(@Valid @RequestBody CreateInvitationRequest request) {
        return ApiResponse.success(invitationService.createInvitation(request));
    }

    @GetMapping("/{id}")
    public ApiResponse<InvitationResponse> getById(@PathVariable Long id) {
        return ApiResponse.success(invitationService.getInvitationById(id));
    }

    @GetMapping("/code/{code}")
    public ApiResponse<InvitationResponse> getByCode(@PathVariable String code) {
        return ApiResponse.success(invitationService.getByInviteCode(code));
    }

    @GetMapping
    public ApiResponse<PageResponse<InvitationResponse>> getByClan(
            @RequestParam Long clanId,
            @RequestParam(required = false) InvitationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").descending());
        return ApiResponse.success(invitationService.getInvitationsByClan(clanId, status, pageable));
    }

    @PostMapping("/code/{code}/accept")
    public ApiResponse<InvitationResponse> accept(@PathVariable String code) {
        return ApiResponse.success(invitationService.acceptInvitation(code));
    }

    @PostMapping("/code/{code}/decline")
    public ApiResponse<InvitationResponse> decline(@PathVariable String code) {
        return ApiResponse.success(invitationService.declineInvitation(code));
    }
}

