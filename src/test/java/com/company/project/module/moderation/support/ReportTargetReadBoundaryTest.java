package com.company.project.module.moderation.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.moderation.dto.request.ReportTargetRequest;
import com.company.project.module.moderation.enums.ReportActorKind;
import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.model.ReportScope;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.PostRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReportTargetReadBoundaryTest {
    private final ClanMembershipRepository memberships = mock(ClanMembershipRepository.class);
    private final MemberAccountLinkRepository links = mock(MemberAccountLinkRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final ReportTargetAccess access = new ReportTargetAccess(mock(ClanAuthorization.class), memberships,
            mock(ClanWebsiteRepository.class), mock(PostRepository.class), links, em);
    private final User owner = User.builder().id(1L).status(UserStatus.ACTIVE).build();
    private final Clan clan = Clan.builder().id(10L).owner(owner).build();
    private final FamilyTree tree = FamilyTree.builder().id(20L).clan(clan).build();
    private FamilyMember member;
    private FamilyRelationship edge;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        member = FamilyMember.builder().id(30L).familyTree(tree).visibility(GenealogyVisibility.MEMBERS_ONLY).build();
        var other = FamilyMember.builder().id(31L).familyTree(tree).visibility(GenealogyVisibility.MEMBERS_ONLY).build();
        edge = FamilyRelationship.builder().id(40L).familyTree(tree).fromMember(member).toMember(other)
                .relationshipType(RelationshipType.PARENT_CHILD).parentageKind(ParentageKind.BIOLOGICAL).parentRole(ParentRole.FATHER)
                .visibility(GenealogyVisibility.MEMBERS_ONLY).status(RelationshipStatus.ACCEPTED).build();
        when(em.find(Clan.class, 10L, LockModeType.PESSIMISTIC_READ)).thenReturn(clan);
        when(em.find(FamilyTree.class, 20L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(tree);
        when(em.find(FamilyMember.class, 30L)).thenReturn(member);
        when(em.find(FamilyMember.class, 31L)).thenReturn(other);
        when(em.find(FamilyRelationship.class, 40L)).thenReturn(edge);
        when(memberships.findByUserIdAndClanId(2L, 10L)).thenReturn(Optional.of(ClanMembership.builder().status(MembershipStatus.ACTIVE).build()));
        TypedQuery<Long> query = mock(TypedQuery.class, RETURNS_SELF);
        when(query.getResultList()).thenReturn(List.of(20L));
        when(em.createQuery(anyString(), eq(Long.class))).thenReturn(query);
    }

    @ParameterizedTest
    @ValueSource(strings = {"other-tree", "archived", "merged", "erasure", "removed", "restricted"})
    void membersCannotResolveAProfileWhoseCurrentScopeOrPrivacyNoLongerAllowsReading(String defect) {
        switch (defect) {
            case "other-tree" -> member.setFamilyTree(FamilyTree.builder().id(99L).clan(clan).build());
            case "archived" -> member.setArchived(true);
            case "merged" -> member.setMergedInto(FamilyMember.builder().id(99L).build());
            case "erasure" -> member.setErasurePending(true);
            case "removed" -> member.setDirectIdentifiersRemoved(true);
            case "restricted" -> member.setVisibility(GenealogyVisibility.RESTRICTED);
            default -> throw new IllegalArgumentException(defect);
        }
        hidden(() -> access.resolve(2L, 10L, selector(ReportTargetType.FAMILY_MEMBER)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-tree", "other-tree", "restricted", "unaccepted"})
    void aRelationshipTargetMustStillBelongToTheSelectedTreeAndBeVisible(String defect) {
        switch (defect) {
            case "no-tree" -> edge.setFamilyTree(null);
            case "other-tree" -> edge.setFamilyTree(FamilyTree.builder().id(99L).clan(clan).build());
            case "restricted" -> edge.setVisibility(GenealogyVisibility.RESTRICTED);
            case "unaccepted" -> edge.setStatus(RelationshipStatus.DISPUTED);
            default -> throw new IllegalArgumentException(defect);
        }
        hidden(() -> access.resolve(2L, 10L, selector(ReportTargetType.FAMILY_RELATIONSHIP)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"status", "timestamp", "tree", "member-null", "member-id", "user-null", "user-id"})
    void staleOrInconsistentConfirmedLinksDoNotBecomeSubjectAttribution(String defect) {
        var targetUser = User.builder().id(3L).build();
        var link = MemberAccountLink.builder().id(50L).familyTree(tree).member(member).targetUser(targetUser)
                .confirmedMember(member).confirmedUser(targetUser).status(AccountLinkStatus.CONFIRMED)
                .confirmedAt(LocalDateTime.of(2026, 1, 1, 0, 0)).build();
        switch (defect) {
            case "status" -> link.setStatus(AccountLinkStatus.REVOKED);
            case "timestamp" -> link.setConfirmedAt(null);
            case "tree" -> link.setFamilyTree(FamilyTree.builder().id(99L).build());
            case "member-null" -> link.setConfirmedMember(null);
            case "member-id" -> link.setConfirmedMember(FamilyMember.builder().id(99L).build());
            case "user-null" -> link.setConfirmedUser(null);
            case "user-id" -> link.setConfirmedUser(User.builder().id(99L).build());
            default -> throw new IllegalArgumentException(defect);
        }
        when(links.findByMemberIdAndStatus(30L, AccountLinkStatus.CONFIRMED)).thenReturn(List.of(link));
        var result = access.resolve(1L, 10L, selector(ReportTargetType.FAMILY_MEMBER));
        assertThat(result.knownActors()).isEmpty();
        verify(em).refresh(link);
    }

    @Test
    void consistentConfirmedLinksProduceAnAttributionBoundToTheirSourceRevision() {
        var subject = User.builder().id(3L).build();
        var link = MemberAccountLink.builder().id(50L).version(6).familyTree(tree).member(member).targetUser(subject)
                .confirmedMember(member).confirmedUser(subject).status(AccountLinkStatus.CONFIRMED)
                .confirmedAt(LocalDateTime.of(2026, 1, 1, 0, 0)).build();
        when(links.findByMemberIdAndStatus(30L, AccountLinkStatus.CONFIRMED)).thenReturn(List.of(link));
        assertThat(access.resolve(1L, 10L, selector(ReportTargetType.FAMILY_MEMBER)).knownActors()).singleElement().satisfies(actor -> {
            assertThat(actor.actorId()).isEqualTo(3L);
            assertThat(actor.kind()).isEqualTo(ReportActorKind.CONFIRMED_SUBJECT);
            assertThat(actor.sourceId()).isEqualTo(50L);
            assertThat(actor.sourceVersion()).isEqualTo(6L);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"clan-absent", "owner-absent", "membership-absent", "membership-inactive", "tree-absent", "tree-moved", "member-absent", "edge-absent"})
    void disappearedAuthorityOrTargetsRemainHiddenRatherThanResolvingStaleRows(String defect) {
        if (defect.equals("clan-absent")) {
            when(em.find(Clan.class, 10L, LockModeType.PESSIMISTIC_READ)).thenReturn(null);
        } else if (defect.equals("owner-absent")) {
            clan.setOwner(null);
        } else if (defect.equals("membership-absent")) {
            when(memberships.findByUserIdAndClanId(2L, 10L)).thenReturn(Optional.empty());
        } else if (defect.equals("membership-inactive")) {
            when(memberships.findByUserIdAndClanId(2L, 10L)).thenReturn(Optional.of(ClanMembership.builder().status(MembershipStatus.INACTIVE).build()));
        } else if (defect.equals("tree-absent")) {
            when(em.find(FamilyTree.class, 20L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(null);
        } else if (defect.equals("tree-moved")) {
            tree.setClan(Clan.builder().id(99L).build());
        } else if (defect.equals("member-absent")) {
            when(em.find(FamilyMember.class, 30L)).thenReturn(null);
        } else {
            when(em.find(FamilyRelationship.class, 40L)).thenReturn(null);
        }
        hidden(() -> access.resolve(2L, 10L, selector(defect.equals("edge-absent") ? ReportTargetType.FAMILY_RELATIONSHIP : ReportTargetType.FAMILY_MEMBER)));
    }

    @ParameterizedTest
    @CsvSource({"CLAN_WEBSITE,website", "POST,website", "POST,post", "FAMILY_MEMBER,tree", "FAMILY_MEMBER,member", "FAMILY_RELATIONSHIP,tree", "FAMILY_RELATIONSHIP,edge"})
    void aReportWithAnIncompleteLiveTargetScopeCannotResolveAnUnrelatedObject(ReportTargetType type, String missing) {
        var scope = new ReportScope(60L, 2L, 10L, type.name(), 30L, 10L, missing.equals("tree") ? null : 20L,
                missing.equals("website") ? null : 70L, missing.equals("post") ? null : 80L,
                missing.equals("member") ? null : 30L, missing.equals("edge") ? null : 40L);
        assertThat(access.current(1L, scope)).isNull();
        verify(em, never()).find(Clan.class, 10L, LockModeType.PESSIMISTIC_READ);
    }

    @ParameterizedTest
    @ValueSource(strings = {"removed-clan", "other-clan", "removed-profile", "changed-target"})
    void currentReportTargetRevalidationReturnsNoStaleObject(String change) {
        var scope = new ReportScope(60L, 2L, 10L, "FAMILY_MEMBER", change.equals("changed-target") ? 99L : 30L,
                change.equals("removed-clan") ? null : change.equals("other-clan") ? 99L : 10L, 20L, null, null, 30L, null);
        if (change.equals("removed-profile")) {
            when(em.find(FamilyMember.class, 30L)).thenReturn(null);
        }
        assertThat(access.current(1L, scope)).isNull();
    }

    private ReportTargetRequest selector(ReportTargetType type) {
        return new ReportTargetRequest(type, 20L, type == ReportTargetType.FAMILY_MEMBER ? 30L : null,
                type == ReportTargetType.FAMILY_RELATIONSHIP ? 40L : null, null);
    }

    private void hidden(Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOf(ReportException.class)
                .satisfies(error -> assertThat(((ReportException) error).getErrorCode()).isEqualTo("RESOURCE_NOT_FOUND"));
    }
}
