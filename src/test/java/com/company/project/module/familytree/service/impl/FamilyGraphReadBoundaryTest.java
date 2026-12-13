package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.dto.response.FamilyGraphResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.entity.TreeNavigationLink;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.enums.TreeNavigationStatus;
import com.company.project.module.familytree.mapper.FamilyGraphMapper;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.repository.TreeNavigationLinkRepository;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.user.entity.User;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Repository-boundary decisions for stale link metadata and reported source cardinality. These
 * controlled results do not simulate SQL filtering, PostgreSQL locking or concurrent hydration.
 */
class FamilyGraphReadBoundaryTest {
    private final FamilyTreeAuthorization authorization = mock(FamilyTreeAuthorization.class);
    private final FamilyMemberRepository members = mock(FamilyMemberRepository.class);
    private final FamilyRelationshipRepository relationships = mock(FamilyRelationshipRepository.class);
    private final SiblingOrderAssertionRepository orders = mock(SiblingOrderAssertionRepository.class);
    private final TreeNavigationLinkRepository navigationLinks = mock(TreeNavigationLinkRepository.class);
    private final FamilyGraphMapper mapper = Mappers.getMapper(FamilyGraphMapper.class);
    private final FamilyGraphServiceImpl service = new FamilyGraphServiceImpl(authorization, members,
            relationships, orders, mapper, navigationLinks);
    private final User owner = User.builder().id(11L).build();
    private final Clan sourceClan = Clan.builder().id(21L).name("Source clan").owner(owner).build();
    private final Clan targetClan = Clan.builder().id(22L).name("Target clan").owner(owner).build();
    private final FamilyTree sourceTree = FamilyTree.builder().id(31L).clan(sourceClan).name("Source tree").build();
    private final FamilyTree targetTree = FamilyTree.builder().id(32L).clan(targetClan)
            .name("Target tree").version(7L).build();
    private final FamilyMember source = person(41L, sourceTree, "Source person");
    private final FamilyMember focus = person(42L, targetTree, "Approved target focus");
    private final FamilyMember older = person(43L, targetTree, "Older child");
    private final FamilyMember younger = person(44L, targetTree, "Younger child");

    @Test
    void anUnknownLinkNeverReadsClanOrTargetProfiles() {
        when(navigationLinks.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.linkedGraph(99L, GraphDirection.FAMILY, 3, 10, 10))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("TreeNavigationLink not found: 99");

        verifyNoInteractions(authorization, members, relationships, orders);
    }

    @ParameterizedTest
    @EnumSource(UnusableLink.class)
    void unusableLinkMetadataCannotAuthorizeAnyTargetSnapshot(UnusableLink state) {
        TreeNavigationLink link = activeLink();
        switch (state) {
            case PENDING -> link.setStatus(TreeNavigationStatus.PENDING);
            case REVOKED -> link.setStatus(TreeNavigationStatus.REVOKED);
            case MISSING_TREE -> link.setTargetTree(null);
            case MISSING_CLAN -> link.setTargetClan(null);
            case OWNERLESS_CLAN -> targetClan.setOwner(null);
            case TREE_OUTSIDE_APPROVED_CLAN -> targetTree.setClan(sourceClan);
            case FOCUS_OUTSIDE_APPROVED_TREE -> focus.setFamilyTree(sourceTree);
        }
        when(navigationLinks.findById(link.getId())).thenReturn(Optional.of(link));

        assertThatThrownBy(() -> service.linkedGraph(link.getId(), GraphDirection.FAMILY, 3, 10, 10))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("TreeNavigationLink not found: 51");

        verify(authorization).readClan(sourceClan.getId());
        verify(authorization, never()).readTree(any());
        verifyNoInteractions(members, relationships, orders);
        assertThat(link.getVersion()).isZero();
        assertThat(targetTree.getVersion()).isEqualTo(7L);
        assertThat(focus.getFullName()).isEqualTo("Approved target focus");
    }

    @Test
    void anUnreadableSourceClanCannotUseApprovalToQueryTheTarget() {
        TreeNavigationLink link = activeLink();
        when(navigationLinks.findById(link.getId())).thenReturn(Optional.of(link));
        when(authorization.readClan(sourceClan.getId()))
                .thenThrow(new ResourceNotFoundException("Clan", sourceClan.getId()));

        assertThatThrownBy(() -> service.linkedGraph(link.getId(), GraphDirection.FAMILY, 3, 10, 10))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("Clan not found: 21");

        verifyNoInteractions(members, relationships, orders);
        assertThat(link.getStatus()).isEqualTo(TreeNavigationStatus.ACTIVE);
        assertThat(link.getTargetFocusMember()).isSameAs(focus);
        assertThat(targetTree.getVersion()).isEqualTo(7L);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void hydrationMustReconfirmTheApprovedFocusBeforeReturningOtherTargetPeople(boolean withheld) {
        TreeNavigationLink link = activeLink();
        when(navigationLinks.findById(link.getId())).thenReturn(Optional.of(link));
        when(members.findAll(memberSpecification())).thenReturn(List.of(focus));
        when(members.findAll(memberSpecification(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(focus, older, younger)));
        when(relationships.findAll(relationshipSpecification(), any(Pageable.class))).thenReturn(Page.empty());
        when(orders.findAll(orderSpecification(), any(Pageable.class))).thenReturn(Page.empty());
        FamilyMember hydratedFocus = person(focus.getId(), targetTree, focus.getFullName());
        hydratedFocus.setDirectIdentifiersRemoved(true);
        when(members.findAllById(anyIterable())).thenReturn(withheld
                ? List.of(hydratedFocus, older, younger) : List.of(older, younger));

        assertThatThrownBy(() -> service.linkedGraph(link.getId(), GraphDirection.FAMILY, 3, 10, 10))
                .isInstanceOf(ResourceNotFoundException.class).hasMessage("TreeNavigationLink not found: 51");

        verify(members).findAllById(eq(Set.of(focus.getId(), older.getId(), younger.getId())));
        verify(authorization).readClan(sourceClan.getId());
        verify(authorization, never()).isOwner(any());
        assertThat(focus.isDirectIdentifiersRemoved()).isFalse();
        assertThat(link.getTargetFocusMember()).isSameAs(focus);
        assertThat(targetTree.getVersion()).isEqualTo(7L);
    }

    @ParameterizedTest
    @MethodSource("sourceFactLimits")
    void sourceFactTotalsControlCompletenessWithoutDiscardingTheReturnedFacts(String kind, boolean overLimit) {
        when(authorization.readTree(targetTree.getId())).thenReturn(targetTree);
        when(authorization.isOwner(targetClan)).thenReturn(true);
        when(members.findAll(memberSpecification(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(focus, older, younger)));
        FamilyRelationship first = parentFact(61L, focus, older);
        FamilyRelationship second = parentFact(62L, focus, younger);
        SiblingOrderAssertion siblingOrder = SiblingOrderAssertion.builder().id(71L).parent(focus)
                .olderMember(older).youngerMember(younger).visibility(GenealogyVisibility.MEMBERS_ONLY)
                .sourceNote("Synthetic documented order").build();
        long edgeTotal = kind.equals("EDGES") ? 40_000L + (overLimit ? 1 : 0) : 2L;
        long orderTotal = kind.equals("ORDERS") ? 10_000L + (overLimit ? 1 : 0) : 1L;
        // The mock reports cardinality with a representative returned slice. H2 integration covers
        // real visibility/scope queries; this case isolates the service's response to repository totals.
        when(relationships.findAll(relationshipSpecification(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(first, second), PageRequest.of(0, 40_000, Sort.by("id")), edgeTotal));
        when(orders.findAll(orderSpecification(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(siblingOrder), PageRequest.of(0, 10_000, Sort.by("id")), orderTotal));

        FamilyGraphSnapshot snapshot = service.snapshot(targetTree.getId(), false, Set.of());
        FamilyGraphResponse rendered = service.graph(targetTree.getId(), null, GraphDirection.FAMILY, 3, 10, 10, false);

        assertThat(snapshot.nodes()).containsOnlyKeys(focus.getId(), older.getId(), younger.getId());
        assertThat(snapshot.edges()).extracting(FamilyGraphSnapshot.Edge::id).containsExactly(first.getId(), second.getId());
        assertThat(snapshot.siblingOrders()).containsExactly(new FamilyGraphSnapshot.Order(focus.getId(), older.getId(),
                younger.getId()));
        assertThat(snapshot.limitReached()).isEqualTo(overLimit);
        assertThat(rendered.nodes()).extracting(FamilyGraphResponse.Node::id)
                .containsExactly(focus.getId(), older.getId(), younger.getId());
        assertThat(rendered.edges()).extracting(FamilyGraphResponse.Edge::id).containsExactly(first.getId(), second.getId());
        assertThat(rendered.version()).isEqualTo(7L);
        assertThat(rendered.limitReached()).isEqualTo(overLimit);
        assertThat(rendered.hasMore()).isEqualTo(overLimit);
        assertThat(rendered.completeness()).isEqualTo(overLimit ? "LIMIT_REACHED" : "SCOPE_COMPLETE");
        verify(relationships, times(2)).findAll(relationshipSpecification(), eq(PageRequest.of(0, 40_000, Sort.by("id"))));
        verify(orders, times(2)).findAll(orderSpecification(), eq(PageRequest.of(0, 10_000, Sort.by("id"))));
        verifyNoInteractions(navigationLinks);
    }

    private static Stream<Arguments> sourceFactLimits() {
        return Stream.of("EDGES", "ORDERS").flatMap(kind -> Stream.of(false, true)
                .map(overLimit -> Arguments.of(kind, overLimit)));
    }

    private TreeNavigationLink activeLink() {
        TreeNavigationLink link = new TreeNavigationLink();
        link.setId(51L);
        link.setSourceClan(sourceClan);
        link.setSourceMember(source);
        link.setTargetClan(targetClan);
        link.setTargetTree(targetTree);
        link.setTargetFocusMember(focus);
        link.setLabel("Approved other genealogy");
        link.setStatus(TreeNavigationStatus.ACTIVE);
        return link;
    }

    private FamilyMember person(long id, FamilyTree tree, String name) {
        return FamilyMember.builder().id(id).familyTree(tree).fullName(name)
                .visibility(GenealogyVisibility.MEMBERS_ONLY).build();
    }

    private FamilyRelationship parentFact(long id, FamilyMember from, FamilyMember to) {
        return FamilyRelationship.builder().id(id).familyTree(targetTree).fromMember(from).toMember(to)
                .relationshipType(RelationshipType.PARENT_CHILD).parentageKind(ParentageKind.ADOPTIVE)
                .parentRole(ParentRole.UNSPECIFIED).episode("documented-adoption-" + id)
                .status(RelationshipStatus.ACCEPTED).visibility(GenealogyVisibility.MEMBERS_ONLY)
                .sourceNote("Synthetic documented parentage").build();
    }

    private Specification<FamilyMember> memberSpecification() {
        return any();
    }

    private Specification<FamilyRelationship> relationshipSpecification() {
        return any();
    }

    private Specification<SiblingOrderAssertion> orderSpecification() {
        return any();
    }

    private enum UnusableLink {
        PENDING, REVOKED, MISSING_TREE, MISSING_CLAN, OWNERLESS_CLAN,
        TREE_OUTSIDE_APPROVED_CLAN, FOCUS_OUTSIDE_APPROVED_TREE
    }
}
