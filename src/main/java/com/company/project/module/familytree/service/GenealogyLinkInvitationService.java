package com.company.project.module.familytree.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.AcceptGenealogyLinkInvitationRequest;
import com.company.project.module.familytree.dto.request.CreateGenealogyLinkInvitationRequest;
import com.company.project.module.familytree.dto.response.GenealogyLinkInvitationPreviewResponse;
import com.company.project.module.familytree.dto.response.GenealogyLinkInvitationResponse;
import com.company.project.module.familytree.enums.GenealogyLinkInvitationStatus;

public interface GenealogyLinkInvitationService {
    GenealogyLinkInvitationResponse create(Long clanId, CreateGenealogyLinkInvitationRequest request);

    GenealogyLinkInvitationPreviewResponse preview(String code);

    GenealogyLinkInvitationResponse accept(Long clanId, AcceptGenealogyLinkInvitationRequest request);

    GenealogyLinkInvitationResponse cancel(Long clanId, Long invitationId);

    GenealogyLinkInvitationResponse get(Long clanId, Long invitationId);

    PageResponse<GenealogyLinkInvitationResponse> list(
            Long clanId, GenealogyLinkInvitationStatus status, int page, int size);
}
