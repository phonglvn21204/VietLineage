package com.company.project.module.invitation.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.invitation.dto.request.CreateInvitationRequest;
import com.company.project.module.invitation.dto.response.InvitationResponse;
import com.company.project.module.invitation.entity.Invitation;
import com.company.project.module.invitation.enums.InvitationStatus;
import com.company.project.module.invitation.mapper.InvitationMapper;
import com.company.project.module.invitation.repository.InvitationRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InvitationServiceImplTest {
    @Mock InvitationRepository invitationRepository;
    @Mock ClanRepository clanRepository;
    @Mock UserRepository userRepository;
    @Mock ClanMembershipRepository membershipRepository;
    @Mock ClanRoleRepository roleRepository;
    @Mock InvitationMapper invitationMapper;
    @Mock ClanAuthorization clanAuthorization;
    @InjectMocks InvitationServiceImpl service;

    @Test void acceptTrustedInvite_emailOnlyBindsToAuthenticatedRecipient() {
        User owner = User.builder().id(2L).email("owner@example.com").build();
        User invitee = User.builder().id(3L).email("a@b.com").build();
        Clan clan = Clan.builder().id(1L).owner(owner).build();
        Invitation invite = Invitation.builder().id(1L).clan(clan).inviter(owner)
                .inviteCode("XYZ789").trustedIssuance(true).inviteeEmail("a@b.com")
                .status(InvitationStatus.PENDING).build();
        when(invitationRepository.findLockedByInviteCode("XYZ789")).thenReturn(Optional.of(invite));
        when(clanAuthorization.caller()).thenReturn(invitee);
        when(roleRepository.findByClanIdAndCode(1L, ClanRoleType.CLAN_MEMBER))
                .thenReturn(Optional.of(ClanRole.builder().id(4L).clan(clan).code(ClanRoleType.CLAN_MEMBER).build()));
        when(invitationRepository.save(invite)).thenReturn(invite);
        when(invitationMapper.toResponse(invite)).thenAnswer(i -> InvitationResponse.builder()
                .id(1L).inviteCode("XYZ789").status(invite.getStatus()).build());
        assertThat(service.acceptInvitation("XYZ789").getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        assertThat(invite.getInvitee().getId()).isEqualTo(3L);
        verify(membershipRepository).save(any(ClanMembership.class));
    }

    @Test void acceptOldUntrustedInviteFailsClosed() {
        Invitation old = Invitation.builder().id(2L).inviteCode("OLD")
                .status(InvitationStatus.PENDING).trustedIssuance(false).build();
        when(invitationRepository.findLockedByInviteCode("OLD")).thenReturn(Optional.of(old));
        assertThatThrownBy(() -> service.acceptInvitation("OLD"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test void createInvitation_requiresOwnerAndRejectsMissingInvitee() {
        CreateInvitationRequest req = new CreateInvitationRequest();
        req.setClanId(1L); req.setInviterId(2L); req.setInviteeId(999L); req.setInviteeEmail("a@b.com");
        User owner = User.builder().id(2L).build();
        Clan clan = Clan.builder().id(1L).owner(owner).build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(clanAuthorization.caller()).thenReturn(owner);
        when(invitationMapper.toEntity(req)).thenReturn(Invitation.builder().inviteeEmail("a@b.com").build());
        when(userRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.createInvitation(req))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(clanAuthorization).requireOwner(clan);
    }
}

