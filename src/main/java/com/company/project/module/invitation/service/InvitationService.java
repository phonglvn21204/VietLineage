package com.company.project.module.invitation.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.invitation.dto.request.CreateInvitationRequest;
import com.company.project.module.invitation.dto.response.InvitationResponse;
import com.company.project.module.invitation.enums.InvitationStatus;
import org.springframework.data.domain.Pageable;

public interface InvitationService {
    InvitationResponse createInvitation(CreateInvitationRequest request);

    InvitationResponse getInvitationById(Long id);

    InvitationResponse getByInviteCode(String inviteCode);

    PageResponse<InvitationResponse> getInvitationsByClan(Long clanId, InvitationStatus status, Pageable pageable);

    PageResponse<InvitationResponse> getMyInvitations(InvitationStatus status, Pageable pageable);

    InvitationResponse acceptInvitation(String inviteCode);

    InvitationResponse declineInvitation(String inviteCode);
}

