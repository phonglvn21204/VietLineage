package com.company.project.module.familytree.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;

import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.response.FamilyMemberResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.mapper.FamilyMemberMapper;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.subscription.service.SubscriptionEntitlementService;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.familytree.validator.MemberProfileValidator;
import com.company.project.module.user.repository.UserRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.Optional;

@ExtendWith(MockitoExtension.class)
class FamilyMemberServiceImplTest {
    @Mock private GenealogyAudit audit;

    @Mock private FamilyMemberRepository familyMemberRepository;
    @Mock private FamilyTreeRepository familyTreeRepository;
    @Mock private UserRepository userRepository;
    @Mock private MemberProfileValidator profileValidator;
    @Mock private FamilyTreeAuthorization authorization;
    @Mock private SubscriptionEntitlementService entitlements;
    @Mock private FamilyMemberMapper familyMemberMapper;

    @InjectMocks private FamilyMemberServiceImpl familyMemberService;

    @Test
    void createMember_success() {
        CreateFamilyMemberRequest request = new CreateFamilyMemberRequest();
        request.setFamilyTreeId(1L);
        when(familyMemberRepository.findTreeClanId(1L)).thenReturn(Optional.of(1L));
        request.setFullName("Nguyen Van A");
        FamilyTree tree = FamilyTree.builder().id(1L).name("Gia pha").build();
        FamilyMember entity = FamilyMember.builder().fullName("Nguyen Van A").build();
        FamilyMember saved =
                FamilyMember.builder().id(1L).fullName("Nguyen Van A").familyTree(tree).build();
        when(authorization.lockTreeForMemberWrite(1L)).thenReturn(tree);
        when(familyMemberMapper.toEntity(request)).thenReturn(entity);
        when(familyMemberRepository.save(any(FamilyMember.class))).thenReturn(saved);
        when(familyMemberMapper.toResponse(saved))
                .thenReturn(
                        FamilyMemberResponse.builder()
                                .id(1L)
                                .familyTreeId(1L)
                                .fullName("Nguyen Van A")
                                .build());

        FamilyMemberResponse result = familyMemberService.createMember(request);

        assertThat(result.getFullName()).isEqualTo("Nguyen Van A");
        verify(entitlements).requireMemberSlot(1L);
        verify(authorization).lockTreeForMemberWrite(1L);
        verify(authorization, never()).lockTreeForWrite(1L);
        verify(audit).record(tree, "CREATE", "MEMBER", 1L, null, saved.getVersion());
    }
}
