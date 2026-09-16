package com.company.project.service.impl;

import com.company.project.dto.request.CreateClanRequest;
import com.company.project.dto.response.ClanResponse;
import com.company.project.entity.Clan;
import com.company.project.mapper.ClanMapper;
import com.company.project.repository.ClanMembershipRepository;
import com.company.project.repository.ClanRepository;
import com.company.project.repository.ClanRoleRepository;
import com.company.project.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClanServiceImplTest {

    @Mock
    private ClanRepository clanRepository;
    @Mock
    private ClanMembershipRepository membershipRepository;
    @Mock
    private ClanRoleRepository roleRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ClanMapper clanMapper;

    @InjectMocks
    private ClanServiceImpl clanService;

    @Test
    void createClan_success() {
        CreateClanRequest request = new CreateClanRequest();
        request.setName("Ho Nguyen");
        request.setCode("HO_NGUYEN");
        Clan entity = Clan.builder().name("Ho Nguyen").code("HO_NGUYEN").build();
        Clan saved = Clan.builder().id(1L).name("Ho Nguyen").code("HO_NGUYEN").build();
        when(clanRepository.save(any(Clan.class))).thenReturn(saved);
        when(clanMapper.toEntity(request)).thenReturn(entity);
        when(clanMapper.toResponse(saved)).thenReturn(ClanResponse.builder().id(1L).name("Ho Nguyen").code("HO_NGUYEN").build());

        ClanResponse result = clanService.createClan(request);

        assertThat(result.getName()).isEqualTo("Ho Nguyen");
    }

    @Test
    void createRole_success() {
        com.company.project.dto.request.CreateClanRoleRequest request =
                new com.company.project.dto.request.CreateClanRoleRequest();
        request.setClanId(1L);
        request.setCode(com.company.project.entity.enums.ClanRoleType.MEMBER);
        Clan clan = Clan.builder().id(1L).name("Ho Nguyen").code("HO_NGUYEN").build();
        com.company.project.entity.ClanRole entity =
                com.company.project.entity.ClanRole.builder().clan(clan).code(com.company.project.entity.enums.ClanRoleType.MEMBER).name("MEMBER").build();
        com.company.project.entity.ClanRole saved =
                com.company.project.entity.ClanRole.builder().id(1L).clan(clan).code(com.company.project.entity.enums.ClanRoleType.MEMBER).name("MEMBER").build();
        when(clanRepository.findById(1L)).thenReturn(java.util.Optional.of(clan));
        when(roleRepository.existsByClanIdAndCode(1L, com.company.project.entity.enums.ClanRoleType.MEMBER)).thenReturn(false);
        when(clanMapper.toRoleEntity(request)).thenReturn(entity);
        when(roleRepository.save(any(com.company.project.entity.ClanRole.class))).thenReturn(saved);
        when(clanMapper.toRoleResponse(saved)).thenReturn(
                com.company.project.dto.response.ClanRoleResponse.builder().id(1L).clanId(1L)
                        .code(com.company.project.entity.enums.ClanRoleType.MEMBER).name("MEMBER").build());

        com.company.project.dto.response.ClanRoleResponse result = clanService.createRole(request);

        assertThat(result.getClanId()).isEqualTo(1L);
    }

    @Test
    void assignRole_wrongClan_throws() {
        com.company.project.dto.request.AssignRoleRequest req = new com.company.project.dto.request.AssignRoleRequest();
        req.setRoleId(9L);
        Clan clanA = Clan.builder().id(1L).build();
        Clan clanB = Clan.builder().id(2L).build();
        com.company.project.entity.ClanMembership membership = com.company.project.entity.ClanMembership.builder()
                .id(1L).clan(clanA).build();
        com.company.project.entity.ClanRole role = com.company.project.entity.ClanRole.builder()
                .id(9L).clan(clanB).code(com.company.project.entity.enums.ClanRoleType.MEMBER).build();
        when(membershipRepository.findByUserIdAndClanId(5L, 1L)).thenReturn(java.util.Optional.of(membership));
        when(roleRepository.findById(9L)).thenReturn(java.util.Optional.of(role));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> clanService.assignRole(1L, 5L, req))
                .isInstanceOf(com.company.project.exception.ValidationException.class);
    }
}
