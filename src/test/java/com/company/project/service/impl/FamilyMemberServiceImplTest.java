package com.company.project.service.impl;

import com.company.project.dto.request.CreateFamilyMemberRequest;
import com.company.project.dto.response.FamilyMemberResponse;
import com.company.project.entity.FamilyMember;
import com.company.project.entity.FamilyTree;
import com.company.project.mapper.FamilyMemberMapper;
import com.company.project.repository.FamilyMemberRepository;
import com.company.project.repository.FamilyTreeRepository;
import com.company.project.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FamilyMemberServiceImplTest {

    @Mock
    private FamilyMemberRepository familyMemberRepository;
    @Mock
    private FamilyTreeRepository familyTreeRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private FamilyMemberMapper familyMemberMapper;

    @InjectMocks
    private FamilyMemberServiceImpl familyMemberService;

    @Test
    void createMember_success() {
        CreateFamilyMemberRequest request = new CreateFamilyMemberRequest();
        request.setFamilyTreeId(1L);
        request.setFullName("Nguyen Van A");
        FamilyTree tree = FamilyTree.builder().id(1L).name("Gia pha").build();
        FamilyMember entity = FamilyMember.builder().fullName("Nguyen Van A").build();
        FamilyMember saved = FamilyMember.builder().id(1L).fullName("Nguyen Van A").familyTree(tree).build();
        when(familyTreeRepository.findById(1L)).thenReturn(Optional.of(tree));
        when(familyMemberMapper.toEntity(request)).thenReturn(entity);
        when(familyMemberRepository.save(any(FamilyMember.class))).thenReturn(saved);
        when(familyMemberMapper.toResponse(saved))
                .thenReturn(FamilyMemberResponse.builder().id(1L).familyTreeId(1L).fullName("Nguyen Van A").build());

        FamilyMemberResponse result = familyMemberService.createMember(request);

        assertThat(result.getFullName()).isEqualTo("Nguyen Van A");
    }
}
