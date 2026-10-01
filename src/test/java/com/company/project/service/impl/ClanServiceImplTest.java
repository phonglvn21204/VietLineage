package com.company.project.service.impl;

import com.company.project.dto.request.AddClanMemberRequest;
import com.company.project.dto.request.AssignRoleRequest;
import com.company.project.dto.request.CreateClanRequest;
import com.company.project.dto.request.CreateClanRoleRequest;
import com.company.project.dto.response.ClanResponse;
import com.company.project.dto.response.ClanRoleResponse;
import com.company.project.entity.Clan;
import com.company.project.entity.ClanMembership;
import com.company.project.entity.ClanRole;
import com.company.project.entity.User;
import com.company.project.entity.enums.ClanRoleType;
import com.company.project.entity.enums.MembershipStatus;
import com.company.project.exception.ResourceNotFoundException;
import com.company.project.exception.ValidationException;
import com.company.project.mapper.ClanMapper;
import com.company.project.repository.ClanMembershipRepository;
import com.company.project.repository.ClanRepository;
import com.company.project.repository.ClanRoleRepository;
import com.company.project.repository.UserRepository;
import com.company.project.service.ClanAuthorization;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClanServiceImplTest {
    @Mock ClanRepository clanRepository;
    @Mock ClanMembershipRepository membershipRepository;
    @Mock ClanRoleRepository roleRepository;
    @Mock UserRepository userRepository;
    @Mock ClanMapper clanMapper;
    @Mock ClanAuthorization clanAuthorization;
    @InjectMocks ClanServiceImpl service;

    @Test void createClan_bootstrapsLeaderAndMemberRoles() {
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
                .containsExactly(ClanRoleType.LEADER, ClanRoleType.MEMBER);
        assertThat(roles.getAllValues()).extracting(ClanRole::getName)
                .containsExactly("Leader", "Member");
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
                .code(ClanRoleType.MEMBER).name("Member").build();
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(5L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(roleRepository.findByClanIdAndCode(1L, ClanRoleType.MEMBER))
                .thenReturn(Optional.of(memberRole));

        service.addMember(1L, request);

        verify(clanAuthorization).requireOwner(clan);
        ArgumentCaptor<ClanMembership> membership = ArgumentCaptor.forClass(ClanMembership.class);
        verify(membershipRepository).save(membership.capture());
        assertThat(membership.getValue().getClan()).isEqualTo(clan);
        assertThat(membership.getValue().getUser()).isEqualTo(user);
        assertThat(membership.getValue().getRole()).isEqualTo(memberRole);
        assertThat(membership.getValue().getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(membership.getValue().getJoinedAt()).isNotNull();
    }

    @Test void addMember_withExplicitRole_usesRequestedRole() {
        Clan clan = Clan.builder().id(1L).build();
        User user = User.builder().id(5L).build();
        ClanRole elderRole = ClanRole.builder().id(9L).clan(clan)
                .code(ClanRoleType.ELDER).name("Elder").build();
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(5L);
        request.setRoleId(9L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(roleRepository.findById(9L)).thenReturn(Optional.of(elderRole));

        service.addMember(1L, request);

        ArgumentCaptor<ClanMembership> membership = ArgumentCaptor.forClass(ClanMembership.class);
        verify(membershipRepository).save(membership.capture());
        assertThat(membership.getValue().getRole()).isEqualTo(elderRole);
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
                .id(9L).clan(clanB).code(ClanRoleType.ELDER).build()));

        assertThatThrownBy(() -> service.addMember(1L, request))
                .isInstanceOf(ValidationException.class);
        verify(clanAuthorization).requireOwner(clanA);
        verify(membershipRepository, never()).save(any(ClanMembership.class));
    }

    @Test void addMember_withoutDefaultMemberRole_doesNotSaveMembership() {
        Clan clan = Clan.builder().id(1L).build();
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(5L);
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(userRepository.findById(5L)).thenReturn(Optional.of(User.builder().id(5L).build()));
        when(roleRepository.findByClanIdAndCode(1L, ClanRoleType.MEMBER))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addMember(1L, request))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(membershipRepository, never()).save(any(ClanMembership.class));
        verify(roleRepository, never()).save(any(ClanRole.class));
    }

    @Test void createRole_requiresOwner() {
        CreateClanRoleRequest request = new CreateClanRoleRequest();
        request.setClanId(1L); request.setCode(ClanRoleType.MEMBER);
        Clan clan = Clan.builder().id(1L).build();
        ClanRole saved = ClanRole.builder().id(3L).clan(clan).code(ClanRoleType.MEMBER).name("Member").build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(clanMapper.toRoleEntity(request)).thenReturn(ClanRole.builder().code(ClanRoleType.MEMBER).name("Member").build());
        when(roleRepository.save(any(ClanRole.class))).thenReturn(saved);
        when(clanMapper.toRoleResponse(saved)).thenReturn(ClanRoleResponse.builder()
                .id(3L).clanId(1L).code(ClanRoleType.MEMBER).name("Member").build());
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
                .id(9L).clan(clanB).code(ClanRoleType.MEMBER).build()));
        assertThatThrownBy(() -> service.assignRole(1L, 5L, request))
                .isInstanceOf(ValidationException.class);
        verify(clanAuthorization).requireOwner(clanA);
    }
}
