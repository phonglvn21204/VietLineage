package com.company.project.service.impl;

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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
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

    @Test void createClan_bootstrapsOwnerRoleAndMembershipInSameTransaction() {
        CreateClanRequest request = new CreateClanRequest();
        request.setName("Ho Nguyen"); request.setCode("HO_NGUYEN");
        User owner = User.builder().id(5L).email("owner@example.com").build();
        Clan entity = Clan.builder().name("Ho Nguyen").code("HO_NGUYEN").build();
        Clan saved = Clan.builder().id(1L).name("Ho Nguyen").code("HO_NGUYEN").owner(owner).build();
        when(clanAuthorization.caller()).thenReturn(owner);
        when(clanMapper.toEntity(request)).thenReturn(entity);
        when(clanRepository.saveAndFlush(any(Clan.class))).thenReturn(saved);
        when(roleRepository.save(any(ClanRole.class))).thenReturn(ClanRole.builder()
                .id(11L).clan(saved).name("Leader").code(ClanRoleType.LEADER).build());
        when(clanMapper.toResponse(saved)).thenReturn(ClanResponse.builder()
                .id(1L).name("Ho Nguyen").code("HO_NGUYEN").build());
        ClanResponse result = service.createClan(request);
        assertThat(result.getId()).isEqualTo(1L);
        assertThat(entity.getOwner()).isEqualTo(owner);
        verify(membershipRepository).save(org.mockito.ArgumentMatchers.argThat(m ->
                m.getUser().getId().equals(5L) && m.getClan().getId().equals(1L)
                        && m.getRole().getCode() == ClanRoleType.LEADER));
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
