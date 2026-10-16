package com.company.project.module.familytree.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.DuplicateSuggestionRepository;
import com.company.project.module.familytree.support.DuplicateDetectionReader;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.MemberDuplicateMatcher;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;
import java.util.Optional;

@ExtendWith(MockitoExtension.class)
class MemberDuplicateServiceImplTest {
    @Mock FamilyTreeAuthorization auth;
    @Mock ClanAuthorization caller;
    @Mock FamilyMemberRepository members;
    @Mock MemberNameRepository names;
    @Mock FamilyRelationshipRepository edges;
    @Mock DuplicateSuggestionRepository reviews;
    private MemberDuplicateServiceImpl service;

    @BeforeEach
    void setup() {
        service = new MemberDuplicateServiceImpl(auth, caller,
                new DuplicateDetectionReader(members, names, edges, new MemberDuplicateMatcher()), reviews);
    }

    @Test
    void invalidLimitIsRejectedBeforeLoadingAnyPrivateData() {
        assertThatThrownBy(() -> service.candidates(1L, 1L, 0)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.candidates(1L, 1L, 51)).isInstanceOf(BadRequestException.class);
        verifyNoInteractions(auth, caller, members, names, edges);
    }

    @Test
    void memberBudgetCannotBeReportedAsAnEmptySuccessfulScan() {
        setupSource();
        when(members.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(FamilyMember.builder().id(1L).build()),
                        PageRequest.of(0, 10_000), 10_001));
        assertLimit();
        verifyNoInteractions(names, edges);
    }

    @Test
    void aliasBudgetFailsClosedBeforeLoadingRelationships() {
        setupSource();
        when(members.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        when(names.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20_000), 20_001));
        assertLimit();
        verifyNoInteractions(edges);
    }

    @Test
    void relationshipBudgetFailsClosedInsteadOfDroppingFamilyEvidence() {
        setupSource();
        when(members.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        when(names.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        when(edges.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 40_000), 40_001));
        assertLimit();
    }

    private void setupSource() {
        when(auth.readTree(1L)).thenReturn(FamilyTree.builder().id(1L).clan(Clan.builder().id(1L).build()).build());
        when(members.findOne(any(Specification.class)))
                .thenReturn(Optional.of(FamilyMember.builder().id(1L).fullName("Test An").build()));
    }

    private void assertLimit() {
        assertThatThrownBy(() -> service.candidates(1L, 1L, 20)).isInstanceOfSatisfying(
                GenealogyException.class, ex -> assertThat(ex.getErrorCode())
                        .isEqualTo("DUPLICATE_SCAN_LIMIT_REACHED"));
    }
}
