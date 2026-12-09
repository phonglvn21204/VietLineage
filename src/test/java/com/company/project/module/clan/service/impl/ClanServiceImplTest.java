package com.company.project.module.clan.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.ValidationException;
import com.company.project.module.clan.dto.request.AddClanMemberRequest;
import com.company.project.module.clan.dto.request.AssignRoleRequest;
import com.company.project.module.clan.dto.request.CreateClanRequest;
import com.company.project.module.clan.dto.request.CreateClanRoleRequest;
import com.company.project.module.clan.dto.response.ClanMemberCandidateResponse;
import com.company.project.module.clan.dto.response.ClanResponse;
import com.company.project.module.clan.dto.response.ClanRoleResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.mapper.ClanMapper;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.repository.ClanHeritageProfileRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.clan.support.ClanOwnershipWriter;
import jakarta.persistence.EntityManager;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.repository.UserRepository;
import jakarta.validation.Validator;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClanServiceImplTest {
    @Mock ClanRepository clanRepository;
    @Mock ClanHeritageProfileRepository heritageProfiles;
    @Mock ClanMembershipRepository membershipRepository;
    @Mock ClanRoleRepository roleRepository;
    @Mock UserRepository userRepository;
    @Mock ClanMapper clanMapper;
    @Mock ClanAuthorization clanAuthorization;
    @Mock ClanOwnershipWriter ownershipWriter;
    @Mock EntityManager em;
    @Mock Validator validator;
    @InjectMocks ClanServiceImpl service;

    @Test void createClan_bootstrapsAdministratorAndMemberRoles() {
        CreateClanRequest request = new CreateClanRequest();
        request.setName("Ho Nguyen"); request.setCode("HO_NGUYEN");
        User owner = User.builder().id(5L).email("owner@example.com").build();
        Clan entity = Clan.builder().name("Ho Nguyen").code("HO_NGUYEN").build();
        Clan saved = Clan.builder().id(1L).name("Ho Nguyen").code("HO_NGUYEN").owner(owner).build();
        when(clanAuthorization.caller()).thenReturn(owner);
        when(clanMapper.toEntity(request)).thenReturn(entity);
        when(clanRepository.saveAndFlush(any(Clan.class))).thenReturn(saved);
        when(roleRepository.save(any(ClanRole.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(clanMapper.toResponse(saved)).thenReturn(ClanResponse.builder()
                .id(1L).name("Ho Nguyen").code("HO_NGUYEN").build());
        ClanResponse result = service.createClan(request);
        assertThat(result.getId()).isEqualTo(1L);
        assertThat(entity.getOwner()).isEqualTo(owner);
        ArgumentCaptor<ClanRole> roles = ArgumentCaptor.forClass(ClanRole.class);
        verify(roleRepository, times(2)).save(roles.capture());
        assertThat(roles.getAllValues()).extracting(ClanRole::getCode)
                .containsExactly(ClanRoleType.CLAN_ADMINISTRATOR, ClanRoleType.CLAN_MEMBER);
        assertThat(roles.getAllValues()).extracting(ClanRole::getName)
                .containsExactly("Clan Administrator", "Clan Member");
        assertThat(roles.getAllValues()).allSatisfy(role -> assertThat(role.getClan()).isEqualTo(saved));
        ArgumentCaptor<ClanMembership> membership = ArgumentCaptor.forClass(ClanMembership.class);
        verify(membershipRepository).save(membership.capture());
        assertThat(membership.getValue().getUser()).isEqualTo(owner);
        assertThat(membership.getValue().getClan()).isEqualTo(saved);
        assertThat(membership.getValue().getRole()).isEqualTo(roles.getAllValues().get(0));
        assertThat(membership.getValue().getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(membership.getValue().getJoinedAt()).isNotNull();
    }

    @Test void addMember_withoutRole_usesDefaultMemberRole() {
        Clan clan = Clan.builder().id(1L).build();
        User user = User.builder().id(5L).build();
        ClanRole memberRole = ClanRole.builder().id(7L).clan(clan)
                .code(ClanRoleType.CLAN_MEMBER).name("Clan Member").build();
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(5L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(roleRepository.findByClanIdAndCode(1L, ClanRoleType.CLAN_MEMBER))
                .thenReturn(Optional.of(memberRole));

        service.addMember(1L, request);

        verify(clanAuthorization).requireOwner(clan);
        ArgumentCaptor<ClanMembership> membership = ArgumentCaptor.forClass(ClanMembership.class);
        verify(membershipRepository).saveAndFlush(membership.capture());
        assertThat(membership.getValue().getClan()).isEqualTo(clan);
        assertThat(membership.getValue().getUser()).isEqualTo(user);
        assertThat(membership.getValue().getRole()).isEqualTo(memberRole);
        assertThat(membership.getValue().getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(membership.getValue().getJoinedAt()).isNotNull();
    }

    @Test void addMember_withExplicitRole_usesRequestedRole() {
        Clan clan = Clan.builder().id(1L).build();
        User user = User.builder().id(5L).build();
        ClanRole managerRole = ClanRole.builder().id(9L).clan(clan)
                .code(ClanRoleType.CLAN_MANAGER).name("Clan Manager").build();
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(5L);
        request.setRoleId(9L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(roleRepository.findById(9L)).thenReturn(Optional.of(managerRole));

        service.addMember(1L, request);

        ArgumentCaptor<ClanMembership> membership = ArgumentCaptor.forClass(ClanMembership.class);
        verify(membershipRepository).saveAndFlush(membership.capture());
        assertThat(membership.getValue().getRole()).isEqualTo(managerRole);
        assertThat(membership.getValue().getStatus()).isEqualTo(MembershipStatus.ACTIVE);
    }

    @Test void addMember_rejectsRoleFromAnotherClan() {
        Clan clanA = Clan.builder().id(1L).build();
        Clan clanB = Clan.builder().id(2L).build();
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(5L);
        request.setRoleId(9L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clanA));
        when(userRepository.findById(5L)).thenReturn(Optional.of(User.builder().id(5L).build()));
        when(roleRepository.findById(9L)).thenReturn(Optional.of(ClanRole.builder()
                .id(9L).clan(clanB).code(ClanRoleType.CLAN_MANAGER).build()));

        assertThatThrownBy(() -> service.addMember(1L, request))
                .isInstanceOf(ValidationException.class);
        verify(clanAuthorization).requireOwner(clanA);
        verify(membershipRepository, never()).saveAndFlush(any(ClanMembership.class));
    }

    @Test void addMember_withoutDefaultMemberRole_doesNotSaveMembership() {
        Clan clan = Clan.builder().id(1L).build();
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(5L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findById(5L)).thenReturn(Optional.of(User.builder().id(5L).build()));
        when(roleRepository.findByClanIdAndCode(1L, ClanRoleType.CLAN_MEMBER))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addMember(1L, request))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(membershipRepository, never()).saveAndFlush(any(ClanMembership.class));
        verify(roleRepository, never()).save(any(ClanRole.class));
    }

    @Test void addMember_rejectsActiveMembership() {
        assertExistingMembershipRejected(MembershipStatus.ACTIVE, "ALREADY_MEMBER");
    }

    @Test void addMember_rejectsPendingMembership() {
        assertExistingMembershipRejected(MembershipStatus.PENDING, "MEMBERSHIP_PENDING");
    }

    @Test void addMember_rejectsBannedMembership() {
        assertExistingMembershipRejected(MembershipStatus.BANNED, "MEMBERSHIP_BANNED");
    }

    @Test void addMember_rejectsRemovedMembership() {
        assertExistingMembershipRejected(MembershipStatus.REMOVED, "MEMBERSHIP_REMOVED");
    }

    @Test void addMember_rejectsInactiveMembership() {
        assertExistingMembershipRejected(MembershipStatus.INACTIVE, "MEMBERSHIP_INACTIVE");
    }

    private void assertExistingMembershipRejected(MembershipStatus status, String code) {
        Clan clan = Clan.builder().id(1L).build();
        User user = User.builder().id(5L).build();
        LocalDateTime joinedAt = LocalDateTime.of(2026, 1, 1, 12, 0);
        ClanMembership existing = ClanMembership.builder().clan(clan).user(user)
                .status(status).joinedAt(joinedAt).build();
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(5L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(membershipRepository.findByUserIdAndClanId(5L, 1L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.addMember(1L, request))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo(code));
        assertThat(existing.getStatus()).isEqualTo(status);
        assertThat(existing.getJoinedAt()).isEqualTo(joinedAt);
        verify(clanAuthorization).requireOwner(clan);
        verify(membershipRepository, never()).saveAndFlush(any(ClanMembership.class));
        verify(roleRepository, never()).findByClanIdAndCode(any(), any());
    }

    @Test void addMember_duplicateRace_translatesConstraintViolation() {
        Clan clan = Clan.builder().id(1L).build();
        User user = User.builder().id(5L).build();
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(5L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(roleRepository.findByClanIdAndCode(1L, ClanRoleType.CLAN_MEMBER))
                .thenReturn(Optional.of(ClanRole.builder().clan(clan).code(ClanRoleType.CLAN_MEMBER).build()));
        when(membershipRepository.saveAndFlush(any(ClanMembership.class))).thenThrow(
                new DataIntegrityViolationException("membership insert failed", new SQLException(
                        "unique constraint uk_clan_memberships_user_clan", "23505")));

        assertThatThrownBy(() -> service.addMember(1L, request))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode()).isEqualTo("ALREADY_MEMBER"));
    }

    @Test void addMember_unrelatedIntegrityViolationIsNotConverted() {
        Clan clan = Clan.builder().id(1L).build();
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(5L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findById(5L)).thenReturn(Optional.of(User.builder().id(5L).build()));
        when(roleRepository.findByClanIdAndCode(1L, ClanRoleType.CLAN_MEMBER))
                .thenReturn(Optional.of(ClanRole.builder().clan(clan).code(ClanRoleType.CLAN_MEMBER).build()));
        when(membershipRepository.saveAndFlush(any(ClanMembership.class))).thenThrow(
                new DataIntegrityViolationException("foreign key failed", new SQLException(
                        "foreign key constraint", "23503")));

        assertThatThrownBy(() -> service.addMember(1L, request))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test void addMember_otherUniqueConstraintIsNotConverted() {
        Clan clan = Clan.builder().id(1L).build();
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(5L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findById(5L)).thenReturn(Optional.of(User.builder().id(5L).build()));
        when(roleRepository.findByClanIdAndCode(1L, ClanRoleType.CLAN_MEMBER))
                .thenReturn(Optional.of(ClanRole.builder().clan(clan).code(ClanRoleType.CLAN_MEMBER).build()));
        when(membershipRepository.saveAndFlush(any(ClanMembership.class))).thenThrow(
                new DataIntegrityViolationException("another unique constraint failed", new SQLException(
                        "unique constraint uk_other_table", "23505")));

        assertThatThrownBy(() -> service.addMember(1L, request))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test void findCandidate_owner_canFindExactUser() {
        Clan clan = Clan.builder().id(1L).build();
        User user = User.builder().id(7L).email("user@example.com")
                .fullName("Test User").avatarUrl("https://example.com/avatar.png").build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        ClanMemberCandidateResponse result = service.findMemberCandidate(1L, "user@example.com");

        assertThat(result.getUserId()).isEqualTo(7L);
        assertThat(result.getEmail()).isEqualTo("user@example.com");
        assertThat(result.getFullName()).isEqualTo("Test User");
        assertThat(result.getAvatarUrl()).isEqualTo("https://example.com/avatar.png");
        assertThat(result.isAlreadyMember()).isFalse();
        assertThat(result.getMembershipStatus()).isNull();
        assertThat(result.getRoleId()).isNull();
        assertThat(result.getRoleName()).isNull();
        InOrder order = inOrder(clanRepository, clanAuthorization, userRepository, membershipRepository);
        order.verify(clanRepository).findById(1L);
        order.verify(clanAuthorization).requireOwner(clan);
        order.verify(userRepository).findByEmail("user@example.com");
        order.verify(membershipRepository).findByUserIdAndClanId(7L, 1L);
    }

    @Test void findCandidate_normalizesEmail() {
        Clan clan = Clan.builder().id(1L).build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findByEmail("user@example.com"))
                .thenReturn(Optional.of(User.builder().id(7L).email("user@example.com").build()));

        service.findMemberCandidate(1L, "  USER@Example.COM  ");

        verify(userRepository).findByEmail("user@example.com");
    }

    @Test void findCandidate_unknownEmail_throwsNotFound() {
        Clan clan = Clan.builder().id(1L).build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));

        assertThatThrownBy(() -> service.findMemberCandidate(1L, "missing@example.com"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Member candidate not found");
        verify(clanAuthorization).requireOwner(clan);
        verify(membershipRepository, never()).findByUserIdAndClanId(any(), any());
    }

    @Test void findCandidate_existingActiveMembership_returnsState() {
        Clan clan = Clan.builder().id(1L).build();
        User user = User.builder().id(7L).email("user@example.com").build();
        ClanRole role = ClanRole.builder().id(9L).name("Clan Member").clan(clan).build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(membershipRepository.findByUserIdAndClanId(7L, 1L))
                .thenReturn(Optional.of(ClanMembership.builder().status(MembershipStatus.ACTIVE).role(role).build()));

        ClanMemberCandidateResponse result = service.findMemberCandidate(1L, "user@example.com");

        assertThat(result.isAlreadyMember()).isTrue();
        assertThat(result.getMembershipStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(result.getRoleId()).isEqualTo(9L);
        assertThat(result.getRoleName()).isEqualTo("Clan Member");
    }

    @Test void findCandidate_existingBannedMembership_returnsState() {
        Clan clan = Clan.builder().id(1L).build();
        User user = User.builder().id(7L).email("user@example.com").build();
        ClanMembership existing = ClanMembership.builder().status(MembershipStatus.BANNED).build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(membershipRepository.findByUserIdAndClanId(7L, 1L)).thenReturn(Optional.of(existing));

        ClanMemberCandidateResponse result = service.findMemberCandidate(1L, "user@example.com");

        assertThat(result.isAlreadyMember()).isTrue();
        assertThat(result.getMembershipStatus()).isEqualTo(MembershipStatus.BANNED);
        assertThat(existing.getStatus()).isEqualTo(MembershipStatus.BANNED);
        verify(membershipRepository, never()).save(any(ClanMembership.class));
    }

    @Test void findCandidate_legacyNullRole_doesNotNpe() {
        Clan clan = Clan.builder().id(1L).build();
        User user = User.builder().id(7L).email("user@example.com").build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(membershipRepository.findByUserIdAndClanId(7L, 1L))
                .thenReturn(Optional.of(ClanMembership.builder().status(MembershipStatus.PENDING).build()));

        ClanMemberCandidateResponse result = service.findMemberCandidate(1L, "user@example.com");

        assertThat(result.isAlreadyMember()).isTrue();
        assertThat(result.getMembershipStatus()).isEqualTo(MembershipStatus.PENDING);
        assertThat(result.getRoleId()).isNull();
        assertThat(result.getRoleName()).isNull();
    }

    @Test void findCandidate_membershipInOtherClanDoesNotLeak() {
        Clan targetClan = Clan.builder().id(2L).build();
        User user = User.builder().id(7L).email("user@example.com").build();
        when(clanRepository.findById(2L)).thenReturn(Optional.of(targetClan));
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));

        ClanMemberCandidateResponse result = service.findMemberCandidate(2L, "user@example.com");

        assertThat(result.isAlreadyMember()).isFalse();
        assertThat(result.getMembershipStatus()).isNull();
        verify(membershipRepository).findByUserIdAndClanId(7L, 2L);
        verify(membershipRepository, never()).findByUserIdAndClanId(7L, 1L);
    }

    @Test void findCandidate_requiresOwnerBeforeUserQuery() {
        Clan clan = Clan.builder().id(1L).build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        doThrow(new AccessDeniedException("Forbidden")).when(clanAuthorization).requireOwner(clan);

        assertThatThrownBy(() -> service.findMemberCandidate(1L, "user@example.com"))
                .isInstanceOf(AccessDeniedException.class);
        verify(userRepository, never()).findByEmail(any());
        verify(membershipRepository, never()).findByUserIdAndClanId(any(), any());
    }

    @Test void createRole_requiresOwner() {
        CreateClanRoleRequest request = new CreateClanRoleRequest();
        request.setClanId(1L); request.setCode(ClanRoleType.CLAN_MEMBER);
        Clan clan = Clan.builder().id(1L).build();
        ClanRole saved = ClanRole.builder().id(3L).clan(clan).code(ClanRoleType.CLAN_MEMBER).name("Clan Member").build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(clanMapper.toRoleEntity(request)).thenReturn(ClanRole.builder().code(ClanRoleType.CLAN_MEMBER).name("Clan Member").build());
        when(roleRepository.save(any(ClanRole.class))).thenReturn(saved);
        when(clanMapper.toRoleResponse(saved)).thenReturn(ClanRoleResponse.builder()
                .id(3L).clanId(1L).code(ClanRoleType.CLAN_MEMBER).name("Clan Member").build());
        assertThat(service.createRole(request).getClanId()).isEqualTo(1L);
        verify(clanAuthorization).requireOwner(clan);
    }

    @Test void assignRole_rejectsRoleFromAnotherClan() {
        AssignRoleRequest request = new AssignRoleRequest(); request.setRoleId(9L);
        Clan clanA = Clan.builder().id(1L).build();
        Clan clanB = Clan.builder().id(2L).build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clanA));
        when(membershipRepository.findByUserIdAndClanId(5L, 1L))
                .thenReturn(Optional.of(ClanMembership.builder().clan(clanA).build()));
        when(roleRepository.findById(9L)).thenReturn(Optional.of(ClanRole.builder()
                .id(9L).clan(clanB).code(ClanRoleType.CLAN_MEMBER).build()));
        assertThatThrownBy(() -> service.assignRole(1L, 5L, request))
                .isInstanceOf(ValidationException.class);
        verify(clanAuthorization).requireOwner(clanA);
    }
}

