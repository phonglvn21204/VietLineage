package com.company.project.module.invitation.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.DuplicateResourceException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.ValidationException;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.invitation.dto.request.CreateInvitationRequest;
import com.company.project.module.invitation.entity.Invitation;
import com.company.project.module.invitation.enums.InvitationStatus;
import com.company.project.module.invitation.mapper.InvitationMapperImpl;
import com.company.project.module.invitation.repository.InvitationRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InvitationDecisionBoundaryTest {
    private final InvitationRepository invitations = mock(InvitationRepository.class);
    private final ClanRepository clans = mock(ClanRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ClanMembershipRepository memberships = mock(ClanMembershipRepository.class);
    private final ClanRoleRepository roles = mock(ClanRoleRepository.class);
    private final ClanAuthorization auth = mock(ClanAuthorization.class);
    private final MailService mail = mock(MailService.class);
    private final InvitationServiceImpl service = new InvitationServiceImpl(invitations, clans, users, memberships,
            roles, new InvitationMapperImpl(), auth, mail);
    private final User owner = User.builder().id(2L).email("owner@example.test").build();
    private final User recipient = User.builder().id(3L).email("recipient@example.test").build();
    private final Clan clan = Clan.builder().id(1L).name("Family").owner(owner).build();
    private Invitation invitation;

    @BeforeEach
    void setup() {
        invitation = Invitation.builder().id(4L).clan(clan).inviter(owner).trustedIssuance(true)
                .inviteeEmail("recipient@example.test").inviteCode("INVITE123456")
                .status(InvitationStatus.PENDING).expiredAt(LocalDateTime.now().plusDays(1)).build();
        when(invitations.findLockedByInviteCode("INVITE123456")).thenReturn(Optional.of(invitation));
        when(invitations.findById(4L)).thenReturn(Optional.of(invitation));
        when(invitations.findByInviteCode("INVITE123456")).thenReturn(Optional.of(invitation));
        when(invitations.save(any())).thenAnswer(call -> call.getArgument(0));
        when(auth.caller()).thenReturn(recipient);
        when(auth.callerId()).thenReturn(3L);
    }

    @Test
    void recipientCanReadAndDeclineOnlyTheTrustedInvitationAddressedToThem() {
        assertThat(service.getInvitationById(4L).getInviteeEmail()).isEqualTo("recipient@example.test");
        assertThat(service.getByInviteCode("INVITE123456").getId()).isEqualTo(4L);
        assertThat(service.declineInvitation("INVITE123456").getStatus()).isEqualTo(InvitationStatus.DECLINED);
        assertThat(invitation.getInvitee()).isSameAs(recipient);
        assertThat(service.getInvitationById(4L).getInviteeId()).isEqualTo(3L);
        verifyNoInteractions(memberships);
    }

    @Test
    void readsFailClosedForUntrustedScopeAndWrongRecipientBinding() {
        invitation.setTrustedIssuance(false);
        assertThatThrownBy(() -> service.getInvitationById(4L)).isInstanceOf(AccessDeniedException.class);
        invitation.setTrustedIssuance(true);
        invitation.setClan(null);
        assertThatThrownBy(() -> service.getInvitationById(4L)).isInstanceOf(AccessDeniedException.class);
        invitation.setClan(clan);
        clan.setOwner(null);
        assertThatThrownBy(() -> service.getByInviteCode("INVITE123456")).isInstanceOf(AccessDeniedException.class);
        clan.setOwner(owner);
        invitation.setInvitee(User.builder().id(9L).build());
        assertThatThrownBy(() -> service.getInvitationById(4L)).isInstanceOf(AccessDeniedException.class);
        invitation.setInvitee(null);
        invitation.setInviteeEmail("other@example.test");
        assertThatThrownBy(() -> service.getInvitationById(4L)).isInstanceOf(AccessDeniedException.class);
        when(auth.callerId()).thenReturn(2L);
        assertThat(service.getInvitationById(4L).getId()).isEqualTo(4L);
    }

    @Test
    void acceptanceChecksIssuerRecipientStateAndExpiryBeforeMembershipWrite() {
        invitation.setTrustedIssuance(false);
        assertThatThrownBy(() -> service.acceptInvitation("INVITE123456")).isInstanceOf(AccessDeniedException.class);
        invitation.setTrustedIssuance(true);
        invitation.setClan(null);
        assertThatThrownBy(() -> service.acceptInvitation("INVITE123456")).isInstanceOf(AccessDeniedException.class);
        invitation.setClan(clan);
        clan.setOwner(null);
        assertThatThrownBy(() -> service.acceptInvitation("INVITE123456")).isInstanceOf(AccessDeniedException.class);
        clan.setOwner(owner);
        invitation.setInviter(null);
        assertThatThrownBy(() -> service.acceptInvitation("INVITE123456")).isInstanceOf(AccessDeniedException.class);
        invitation.setInviter(User.builder().id(9L).build());
        assertThatThrownBy(() -> service.acceptInvitation("INVITE123456")).isInstanceOf(AccessDeniedException.class);
        invitation.setInviter(owner);
        invitation.setInviteeEmail("different@example.test");
        assertThatThrownBy(() -> service.acceptInvitation("INVITE123456")).isInstanceOf(AccessDeniedException.class);
        invitation.setInviteeEmail("recipient@example.test");
        invitation.setInvitee(User.builder().id(9L).build());
        assertThatThrownBy(() -> service.acceptInvitation("INVITE123456")).isInstanceOf(AccessDeniedException.class);
        invitation.setInvitee(null);
        invitation.setStatus(InvitationStatus.ACCEPTED);
        assertThatThrownBy(() -> service.acceptInvitation("INVITE123456")).isInstanceOf(ValidationException.class);
        invitation.setStatus(InvitationStatus.PENDING);
        invitation.setExpiredAt(LocalDateTime.now().minusDays(1));
        assertThatThrownBy(() -> service.acceptInvitation("INVITE123456")).isInstanceOf(ValidationException.class);
        assertThat(invitation.getStatus()).isEqualTo(InvitationStatus.EXPIRED);
        verifyNoInteractions(memberships);
    }

    @Test
    void acceptanceNeverReactivatesExistingMembershipAndRequiresDefaultRole() {
        when(memberships.existsByUserIdAndClanId(3L, 1L)).thenReturn(true);
        assertThatThrownBy(() -> service.acceptInvitation("INVITE123456"))
                .isInstanceOf(DuplicateResourceException.class);
        // The mocked repository does not roll back the in-memory entity between requests.
        invitation.setStatus(InvitationStatus.PENDING);
        when(memberships.existsByUserIdAndClanId(3L, 1L)).thenReturn(false);
        assertThatThrownBy(() -> service.acceptInvitation("INVITE123456"))
                .isInstanceOf(ResourceNotFoundException.class);
        invitation.setStatus(InvitationStatus.PENDING);
        when(roles.findByClanIdAndCode(1L, ClanRoleType.CLAN_MEMBER))
                .thenReturn(Optional.of(ClanRole.builder().id(5L).build()));
        assertThat(service.acceptInvitation("INVITE123456").getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        verify(memberships).save(any());
    }

    @Test
    void creationBindsAuthenticatedIssuerAndValidatesExistingRecipientIdentity() {
        CreateInvitationRequest request = new CreateInvitationRequest();
        request.setClanId(1L);
        request.setInviterId(9L);
        request.setInviteeEmail("Recipient@Example.Test ");
        when(clans.findById(1L)).thenReturn(Optional.of(clan));
        when(auth.caller()).thenReturn(owner);
        assertThatThrownBy(() -> service.createInvitation(request)).isInstanceOf(AccessDeniedException.class);
        request.setInviterId(2L);
        request.setInviteeId(3L);
        when(users.findById(3L)).thenReturn(Optional.of(recipient));
        request.setInviteeEmail("wrong@example.test");
        assertThatThrownBy(() -> service.createInvitation(request)).isInstanceOf(BadRequestException.class);
        request.setInviteeEmail("Recipient@Example.Test ");
        var result = service.createInvitation(request);
        assertThat(result.getInviteeId()).isEqualTo(3L);
        assertThat(result.getStatus()).isEqualTo(InvitationStatus.PENDING);
        assertThat(result.getInviteCode()).hasSize(12);
        verify(mail).sendClanInvitation(any(), any(), any());
    }

    @Test
    void duplicateIssuedCodeAndMissingResourcesFailBeforeSendingMail() {
        CreateInvitationRequest request = new CreateInvitationRequest();
        request.setClanId(1L);
        request.setInviterId(2L);
        request.setInviteeEmail("recipient@example.test");
        assertThatThrownBy(() -> service.createInvitation(request)).isInstanceOf(ResourceNotFoundException.class);
        when(clans.findById(1L)).thenReturn(Optional.of(clan));
        when(auth.caller()).thenReturn(owner);
        when(invitations.existsByInviteCode(any())).thenReturn(true);
        assertThatThrownBy(() -> service.createInvitation(request)).isInstanceOf(DuplicateResourceException.class);
        verifyNoInteractions(mail);
    }

    @Test
    void responseMappingPreservesOptionalRecipientAndOnlyTrustedIds() {
        var mapper = new InvitationMapperImpl();
        assertThat(mapper.toResponse(null)).isNull();
        assertThat(mapper.toEntity(null)).isNull();
        Invitation withoutPeople = Invitation.builder().id(4L).inviteeEmail("recipient@example.test").build();
        assertThat(mapper.toResponse(withoutPeople).getClanId()).isNull();
        assertThat(mapper.toResponse(withoutPeople).getInviterId()).isNull();
        assertThat(mapper.toResponse(withoutPeople).getInviteeId()).isNull();
        withoutPeople.setClan(Clan.builder().build());
        withoutPeople.setInviter(User.builder().build());
        withoutPeople.setInvitee(User.builder().build());
        assertThat(mapper.toResponse(withoutPeople).getClanId()).isNull();
        assertThat(mapper.toResponse(withoutPeople).getInviterId()).isNull();
        assertThat(mapper.toResponse(withoutPeople).getInviteeId()).isNull();
        withoutPeople.setClan(clan);
        withoutPeople.setInviter(owner);
        withoutPeople.setInvitee(recipient);
        assertThat(mapper.toResponse(withoutPeople).getClanId()).isEqualTo(1L);
        assertThat(mapper.toResponse(withoutPeople).getInviterId()).isEqualTo(2L);
        assertThat(mapper.toResponse(withoutPeople).getInviteeId()).isEqualTo(3L);
    }

    @Test
    void listingAndNoExpiryInvitationFollowOwnerAndRecipientRules() {
        var page = org.springframework.data.domain.PageRequest.of(0, 10);
        when(clans.findById(1L)).thenReturn(Optional.of(clan));
        when(invitations.findByClanIdAndStatus(1L, InvitationStatus.PENDING, page))
                .thenReturn(org.springframework.data.domain.Page.empty(page));
        when(invitations.findByClanId(1L, page)).thenReturn(org.springframework.data.domain.Page.empty(page));
        assertThat(service.getInvitationsByClan(1L, InvitationStatus.PENDING, page).getContent()).isEmpty();
        assertThat(service.getInvitationsByClan(1L, null, page).getContent()).isEmpty();
        verify(auth, org.mockito.Mockito.times(2)).requireOwner(clan);

        invitation.setExpiredAt(null);
        assertThat(service.declineInvitation("INVITE123456").getStatus()).isEqualTo(InvitationStatus.DECLINED);
    }
}
