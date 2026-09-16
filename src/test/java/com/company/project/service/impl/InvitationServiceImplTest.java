package com.company.project.service.impl;

import com.company.project.dto.request.CreateInvitationRequest;
import com.company.project.dto.response.InvitationResponse;
import com.company.project.entity.Clan;
import com.company.project.entity.ClanMembership;
import com.company.project.entity.Invitation;
import com.company.project.entity.enums.InvitationStatus;
import com.company.project.entity.User;
import com.company.project.mapper.InvitationMapper;
import com.company.project.repository.ClanMembershipRepository;
import com.company.project.repository.ClanRepository;
import com.company.project.repository.InvitationRepository;
import com.company.project.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InvitationServiceImplTest {

    @Mock
    private InvitationRepository invitationRepository;
    @Mock
    private ClanRepository clanRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ClanMembershipRepository membershipRepository;
    @Mock
    private InvitationMapper invitationMapper;

    @InjectMocks
    private InvitationServiceImpl invitationService;

    @Test
    void acceptInvitation_success() {
        Invitation invitation = Invitation.builder().id(1L).inviteCode("ABC123")
                .status(InvitationStatus.PENDING).build();
        Invitation accepted = Invitation.builder().id(1L).inviteCode("ABC123")
                .status(InvitationStatus.ACCEPTED).build();
        when(invitationRepository.findByInviteCode("ABC123")).thenReturn(Optional.of(invitation));
        when(invitationRepository.save(any(Invitation.class))).thenReturn(accepted);
        when(invitationMapper.toResponse(accepted))
                .thenReturn(InvitationResponse.builder().id(1L).inviteCode("ABC123")
                        .status(InvitationStatus.ACCEPTED).build());

        InvitationResponse result = invitationService.acceptInvitation("ABC123");

        assertThat(result.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        verify(membershipRepository, never()).save(any(ClanMembership.class));
    }

    @Test
    void acceptInvitation_withInvitee_createsMembership() {
        Clan clan = Clan.builder().id(1L).build();
        User invitee = User.builder().id(3L).email("a@b.com").build();
        Invitation invitation = Invitation.builder().id(1L).inviteCode("XYZ789")
                .clan(clan).invitee(invitee).inviteeEmail("a@b.com")
                .status(InvitationStatus.PENDING).build();
        Invitation accepted = Invitation.builder().id(1L).inviteCode("XYZ789")
                .clan(clan).invitee(invitee).inviteeEmail("a@b.com")
                .status(InvitationStatus.ACCEPTED).build();
        when(invitationRepository.findByInviteCode("XYZ789")).thenReturn(Optional.of(invitation));
        when(membershipRepository.existsByUserIdAndClanId(3L, 1L)).thenReturn(false);
        when(invitationRepository.save(any(Invitation.class))).thenReturn(accepted);
        when(invitationMapper.toResponse(accepted))
                .thenReturn(InvitationResponse.builder().id(1L).inviteCode("XYZ789")
                        .status(InvitationStatus.ACCEPTED).build());

        InvitationResponse result = invitationService.acceptInvitation("XYZ789");

        assertThat(result.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        verify(membershipRepository).save(any(ClanMembership.class));
    }

    @Test
    void createInvitation_inviteeNotFound_throws() {
        CreateInvitationRequest request = new CreateInvitationRequest();
        request.setClanId(1L);
        request.setInviterId(2L);
        request.setInviteeEmail("a@b.com");
        request.setInviteeId(999L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(Clan.builder().id(1L).build()));
        when(userRepository.findById(2L)).thenReturn(Optional.of(User.builder().id(2L).build()));
        when(userRepository.findById(999L)).thenReturn(Optional.empty());
        when(invitationMapper.toEntity(request)).thenReturn(Invitation.builder().inviteeEmail("a@b.com").build());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> invitationService.createInvitation(request))
                .isInstanceOf(com.company.project.exception.ResourceNotFoundException.class)
                .hasMessageContaining("Invitee user not found: 999");
    }

    @Test
    void createInvitation_withInviteeId_success() {
        CreateInvitationRequest request = new CreateInvitationRequest();
        request.setClanId(1L);
        request.setInviterId(2L);
        request.setInviteeEmail("a@b.com");
        request.setInviteeId(3L);
        Clan clan = Clan.builder().id(1L).build();
        User inviter = User.builder().id(2L).build();
        User invitee = User.builder().id(3L).email("a@b.com").build();
        Invitation entity = Invitation.builder().inviteeEmail("a@b.com").build();
        Invitation saved = Invitation.builder().id(1L).inviteeEmail("a@b.com").invitee(invitee)
                .status(InvitationStatus.PENDING).build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findById(2L)).thenReturn(Optional.of(inviter));
        when(userRepository.findById(3L)).thenReturn(Optional.of(invitee));
        when(invitationMapper.toEntity(request)).thenReturn(entity);
        when(invitationRepository.save(any(Invitation.class))).thenReturn(saved);
        when(invitationMapper.toResponse(saved))
                .thenReturn(InvitationResponse.builder().id(1L).inviteeId(3L).status(InvitationStatus.PENDING).build());

        InvitationResponse result = invitationService.createInvitation(request);

        assertThat(result.getInviteeId()).isEqualTo(3L);
    }
}
