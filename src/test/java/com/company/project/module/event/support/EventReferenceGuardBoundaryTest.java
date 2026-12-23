package com.company.project.module.event.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.model.EventValues;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.LocationVisibility;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

class EventReferenceGuardBoundaryTest {
    private final FamilyMemberRepository members = mock(FamilyMemberRepository.class);
    private final FamilyTreeRepository trees = mock(FamilyTreeRepository.class);
    private final EventRepository events = mock(EventRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final ClanRepository clans = mock(ClanRepository.class);
    private final EventReferenceGuard guard = new EventReferenceGuard(members, trees, events,
            em, clans);

    @BeforeEach
    void lockClanExists() {
        when(clans.lockId(2L)).thenReturn(Optional.of(2L));
    }

    @Test
    void currentAndCandidateTreesAreLockedInStableOrder() {
        when(events.findRelatedTreeId(2L, 3L)).thenReturn(Optional.of(8L));
        when(members.findTreeId(4L)).thenReturn(Optional.of(5L));
        doReturn(Optional.of(tree(5L, 2L))).when(trees).findOneById(5L);
        doReturn(Optional.of(tree(8L, 2L))).when(trees).findOneById(8L);
        assertThat(guard.lockTrees(2L, 3L, 4L)).containsExactly(5L, 8L);
        assertThat(guard.lockTrees(2L, null, null)).isEmpty();
    }

    @Test
    void missingOrForeignCandidateTreeIsRejected() {
        assertThatThrownBy(() -> guard.lockTrees(2L, null, 4L)).isInstanceOf(EventException.class);
        when(members.findTreeId(4L)).thenReturn(Optional.of(5L));
        assertThatThrownBy(() -> guard.lockTrees(2L, null, 4L)).isInstanceOf(EventException.class);
        doReturn(Optional.of(tree(5L, 9L))).when(trees).findOneById(5L);
        assertThatThrownBy(() -> guard.lockTrees(2L, null, 4L)).isInstanceOf(EventException.class);
    }

    @Test
    void foreignCurrentTreeIsHiddenAsNotFound() {
        when(events.findRelatedTreeId(2L, 3L)).thenReturn(Optional.of(8L));
        doReturn(Optional.of(tree(8L, 9L))).when(trees).findOneById(8L);
        assertThatThrownBy(() -> guard.lockTrees(2L, 3L, null)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void currentMemberMustStillBelongToClanAndLockedTree() {
        Event event = mock(Event.class);
        FamilyMember member = mock(FamilyMember.class);
        FamilyTree familyTree = tree(5L, 9L);
        when(event.getClan()).thenReturn(Clan.builder().id(2L).build());
        when(event.getRelatedMember()).thenReturn(member);
        when(member.getFamilyTree()).thenReturn(familyTree);
        assertThatThrownBy(() -> guard.requireCurrent(event, Set.of(5L))).isInstanceOf(ResourceNotFoundException.class);

        when(familyTree.getClan()).thenReturn(Clan.builder().id(2L).build());
        assertThatThrownBy(() -> guard.requireCurrent(event, Set.of(8L))).isInstanceOf(EventException.class);
    }

    @Test
    void erasedOrPendingMemberCannotRemainOnEvent() {
        Event event = mock(Event.class);
        FamilyMember member = mock(FamilyMember.class);
        when(event.getClan()).thenReturn(Clan.builder().id(2L).build());
        when(event.getRelatedMember()).thenReturn(member);
        doReturn(tree(5L, 2L)).when(member).getFamilyTree();
        when(member.isErasurePending()).thenReturn(true);
        assertThatThrownBy(() -> guard.requireCurrent(event, Set.of(5L))).isInstanceOf(EventException.class);
        when(member.isErasurePending()).thenReturn(false);
        when(member.isDirectIdentifiersRemoved()).thenReturn(true);
        assertThatThrownBy(() -> guard.requireCurrent(event, Set.of(5L))).isInstanceOf(EventException.class);
    }

    @Test
    void existingArchivedReferenceMayBeRetainedButCannotBeNewlyAttached() {
        FamilyMember member = mock(FamilyMember.class);
        when(member.getId()).thenReturn(4L);
        doReturn(tree(5L, 2L)).when(member).getFamilyTree();
        when(member.isArchived()).thenReturn(true);
        when(members.findById(4L)).thenReturn(Optional.of(member));
        EventValues values = new EventValues("Event", null, EventType.OTHER, null, null, 4L, null);
        assertThat(guard.resolve(2L, values, 4L, false).member()).isSameAs(member);
        assertThatThrownBy(() -> guard.resolve(2L, values, null, false)).isInstanceOf(EventException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shareableReferencesRequireMemberAndLocationVisibility() {
        FamilyMember member = mock(FamilyMember.class);
        doReturn(tree(5L, 2L)).when(member).getFamilyTree();
        when(member.getVisibility()).thenReturn(GenealogyVisibility.MEMBERS_ONLY);
        when(members.findById(4L)).thenReturn(Optional.of(member));
        Location location = mock(Location.class);
        when(location.getVisibility()).thenReturn(LocationVisibility.PRIVATE);
        TypedQuery<Location> query = mock(TypedQuery.class);
        when(em.createQuery(anyString(), eq(Location.class))).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.setLockMode(LockModeType.PESSIMISTIC_READ)).thenReturn(query);
        when(query.getResultStream()).thenAnswer(call -> Stream.of(location));
        EventValues values = new EventValues("Event", null, EventType.OTHER, null, null, 4L, 8L);

        assertThatThrownBy(() -> guard.resolve(2L, values, null, true)).isInstanceOf(EventException.class);
        when(location.getVisibility()).thenReturn(LocationVisibility.MEMBERS_ONLY);
        assertThat(guard.resolve(2L, values, null, true).location()).isSameAs(location);
        when(location.getVisibility()).thenReturn(LocationVisibility.PUBLIC);
        assertThat(guard.resolve(2L, values, null, true).location()).isSameAs(location);
    }

    @Test
    void archivedAndMergedMembersCannotBecomePublicReferencesEvenWhenPreviouslyLinked() {
        FamilyMember member = mock(FamilyMember.class);
        when(member.getId()).thenReturn(4L);
        when(member.getImportedToTreeId()).thenReturn(null);
        doReturn(tree(5L, 2L)).when(member).getFamilyTree();
        when(member.getVisibility()).thenReturn(GenealogyVisibility.MEMBERS_ONLY);
        when(members.findById(4L)).thenReturn(Optional.of(member));
        EventValues values = new EventValues("Event", null, EventType.OTHER, null, null, 4L, null);
        when(member.isArchived()).thenReturn(true);
        assertThatThrownBy(() -> guard.resolve(2L, values, 4L, true)).isInstanceOf(EventException.class);
        when(member.isArchived()).thenReturn(false);
        when(member.getMergedInto()).thenReturn(mock(FamilyMember.class));
        assertThatThrownBy(() -> guard.resolve(2L, values, 4L, true)).isInstanceOf(EventException.class);
        when(member.getMergedInto()).thenReturn(null);
        when(member.getVisibility()).thenReturn(GenealogyVisibility.RESTRICTED);
        assertThatThrownBy(() -> guard.resolve(2L, values, 4L, true)).isInstanceOf(EventException.class);
    }

    @Test
    void importedHistoricalReferenceCanStaySharedButCannotBeNewlyAttachedOrBypassPrivacy() {
        FamilyMember member = mock(FamilyMember.class);
        when(member.getId()).thenReturn(4L);
        doReturn(tree(5L, 2L)).when(member).getFamilyTree();
        when(member.isArchived()).thenReturn(true);
        when(member.getImportedToTreeId()).thenReturn(9L);
        when(member.getVisibility()).thenReturn(GenealogyVisibility.MEMBERS_ONLY);
        when(members.findById(4L)).thenReturn(Optional.of(member));
        EventValues values = new EventValues("Event", null, EventType.OTHER, null, null, 4L, null);
        assertThat(guard.resolve(2L, values, 4L, true).member()).isSameAs(member);
        assertThatThrownBy(() -> guard.resolve(2L, values, null, true)).isInstanceOf(EventException.class);
        when(member.getVisibility()).thenReturn(GenealogyVisibility.RESTRICTED);
        assertThatThrownBy(() -> guard.resolve(2L, values, 4L, true)).isInstanceOf(EventException.class);
        when(member.getVisibility()).thenReturn(GenealogyVisibility.MEMBERS_ONLY);
        when(member.isErasurePending()).thenReturn(true);
        assertThatThrownBy(() -> guard.resolve(2L, values, 4L, true)).isInstanceOf(EventException.class);
    }

    private FamilyTree tree(Long id, Long clanId) {
        FamilyTree tree = mock(FamilyTree.class);
        when(tree.getId()).thenReturn(id);
        when(tree.getClan()).thenReturn(Clan.builder().id(clanId).build());
        return tree;
    }
}
