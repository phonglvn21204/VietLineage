package com.company.project.service;

import com.company.project.dto.request.CreateInvitationRequest;
import com.company.project.dto.response.InvitationResponse;
import com.company.project.dto.response.PageResponse;
import com.company.project.entity.enums.InvitationStatus;
import org.springframework.data.domain.Pageable;

public interface InvitationService {
    InvitationResponse createInvitation(CreateInvitationRequest request);
    InvitationResponse getInvitationById(Long id);
    InvitationResponse getByInviteCode(String inviteCode);
    PageResponse<InvitationResponse> getInvitationsByClan(Long clanId, InvitationStatus status, Pageable pageable);
    InvitationResponse acceptInvitation(String inviteCode);
    InvitationResponse declineInvitation(String inviteCode);
}
