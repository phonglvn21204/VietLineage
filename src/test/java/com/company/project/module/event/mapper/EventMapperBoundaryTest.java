package com.company.project.module.event.mapper;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.entity.Event;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.location.entity.Location;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EventMapperBoundaryTest {
    private final EventMapper mapper = new EventMapperImpl();

    @Test
    void optionalReferencesAreAbsentWithoutLeakingInactiveResponsibleName() {
        assertThat(mapper.toResponse(null)).isNull();
        assertThat(mapper.toSummary(null)).isNull();
        assertThat(mapper.toValues(null)).isNull();
        Event event = mock(Event.class);
        when(event.getId()).thenReturn(10L);
        var empty = mapper.toResponse(event);
        assertThat(empty.relatedMemberId()).isNull();
        assertThat(empty.relatedTreeId()).isNull();
        assertThat(empty.locationId()).isNull();
        assertThat(empty.responsibleName()).isNull();
        User responsible = mock(User.class);
        when(responsible.getId()).thenReturn(5L);
        when(responsible.getStatus()).thenReturn(UserStatus.INACTIVE);
        when(event.getResponsibleUser()).thenReturn(responsible);
        assertThat(mapper.toResponse(event).responsibleUserId()).isEqualTo(5L);
        assertThat(mapper.toResponse(event).responsibleName()).isNull();
    }

    @Test
    void authorizedReferencesMapTheSameIdentityAcrossDetailSummaryAndValues() {
        Event event = mock(Event.class);
        Clan clan = mock(Clan.class);
        User organizer = mock(User.class);
        User responsible = mock(User.class);
        FamilyMember member = mock(FamilyMember.class);
        FamilyTree tree = mock(FamilyTree.class);
        Location location = mock(Location.class);
        when(event.getClan()).thenReturn(clan);
        when(event.getOrganizer()).thenReturn(organizer);
        when(event.getResponsibleUser()).thenReturn(responsible);
        when(event.getRelatedMember()).thenReturn(member);
        when(event.getLocation()).thenReturn(location);
        when(member.getFamilyTree()).thenReturn(tree);
        when(clan.getId()).thenReturn(1L);
        when(organizer.getId()).thenReturn(2L);
        when(member.getId()).thenReturn(3L);
        when(tree.getId()).thenReturn(4L);
        when(location.getId()).thenReturn(5L);
        when(responsible.getId()).thenReturn(6L);
        when(responsible.getStatus()).thenReturn(UserStatus.ACTIVE);
        when(responsible.getFullName()).thenReturn("Active owner");
        var detail = mapper.toResponse(event);
        var summary = mapper.toSummary(event);
        var values = mapper.toValues(event);
        assertThat(detail.clanId()).isEqualTo(1L);
        assertThat(detail.organizerId()).isEqualTo(2L);
        assertThat(detail.relatedMemberId()).isEqualTo(summary.relatedMemberId()).isEqualTo(3L);
        assertThat(detail.relatedTreeId()).isEqualTo(summary.relatedTreeId()).isEqualTo(4L);
        assertThat(detail.locationId()).isEqualTo(values.locationId()).isEqualTo(5L);
        assertThat(detail.responsibleUserId()).isEqualTo(values.responsibleUserId()).isEqualTo(6L);
        assertThat(detail.responsibleName()).isEqualTo("Active owner");
    }

    @Test
    void referencesWithMissingDatabaseIdsMapAsAbsent() {
        Event event = mock(Event.class);
        Clan clan = mock(Clan.class);
        User organizer = mock(User.class);
        User responsible = mock(User.class);
        FamilyMember member = mock(FamilyMember.class);
        FamilyTree tree = mock(FamilyTree.class);
        FamilyBranch branch = mock(FamilyBranch.class);
        Location location = mock(Location.class);
        when(event.getClan()).thenReturn(clan);
        when(event.getOrganizer()).thenReturn(organizer);
        when(event.getResponsibleUser()).thenReturn(responsible);
        when(event.getRelatedMember()).thenReturn(member);
        when(event.getLocation()).thenReturn(location);
        when(event.getBranch()).thenReturn(branch);
        when(member.getFamilyTree()).thenReturn(tree);
        when(clan.getId()).thenReturn(null);
        when(organizer.getId()).thenReturn(null);
        when(responsible.getId()).thenReturn(null);
        when(member.getId()).thenReturn(null);
        when(tree.getId()).thenReturn(null);
        when(branch.getId()).thenReturn(null);
        when(location.getId()).thenReturn(null);

        var detail = mapper.toResponse(event);
        var summary = mapper.toSummary(event);
        var values = mapper.toValues(event);
        assertThat(detail.branchId()).isNull();
        assertThat(detail.clanId()).isNull();
        assertThat(detail.organizerId()).isNull();
        assertThat(detail.relatedMemberId()).isNull();
        assertThat(detail.relatedTreeId()).isNull();
        assertThat(detail.locationId()).isNull();
        assertThat(detail.responsibleUserId()).isNull();
        assertThat(summary.relatedTreeId()).isNull();
        assertThat(values.relatedMemberId()).isNull();
    }
}
