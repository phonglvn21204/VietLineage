package com.company.project.module.familytree.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.familytree.dto.request.CreateFamilyTreeRequest;
import com.company.project.module.familytree.dto.response.FamilyTreeResponse;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.mapper.FamilyTreeMapper;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.subscription.service.SubscriptionEntitlementService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

@ExtendWith(MockitoExtension.class)
class FamilyTreeServiceImplTest {

    @Mock private FamilyTreeRepository familyTreeRepository;
    @Mock private ClanRepository clanRepository;
    @Mock private FamilyTreeMapper familyTreeMapper;
    @Mock private FamilyTreeAuthorization authorization;
    @Mock private SubscriptionEntitlementService entitlements;

    @InjectMocks private FamilyTreeServiceImpl familyTreeService;

    @Test
    void createFamilyTree_success() {
        CreateFamilyTreeRequest request = new CreateFamilyTreeRequest();
        request.setClanId(1L);
        request.setName("Gia pha chi 1");
        Clan clan = Clan.builder().id(1L).name("Ho Nguyen").build();
        FamilyTree entity = FamilyTree.builder().name("Gia pha chi 1").build();
        FamilyTree saved = FamilyTree.builder().id(1L).name("Gia pha chi 1").clan(clan).build();
        when(clanRepository.findById(1L)).thenReturn(Optional.of(clan));
        when(familyTreeMapper.toEntity(request)).thenReturn(entity);
        when(familyTreeRepository.save(any(FamilyTree.class))).thenReturn(saved);
        when(familyTreeMapper.toResponse(saved))
                .thenReturn(
                        FamilyTreeResponse.builder()
                                .id(1L)
                                .clanId(1L)
                                .name("Gia pha chi 1")
                                .build());

        FamilyTreeResponse result = familyTreeService.createFamilyTree(request);

        assertThat(result.getClanId()).isEqualTo(1L);
    }
}
