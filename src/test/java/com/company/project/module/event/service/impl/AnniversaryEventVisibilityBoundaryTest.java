package com.company.project.module.event.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.dto.request.AnniversaryDirectoryRequest;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.user.entity.User;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.jpa.domain.Specification;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnniversaryEventVisibilityBoundaryTest {
    private final EventAuthorization auth = mock(EventAuthorization.class);
    private final FamilyMemberRepository members = mock(FamilyMemberRepository.class);
    private final EventRepository events = mock(EventRepository.class);
    private final AnniversaryDirectoryServiceImpl service = new AnniversaryDirectoryServiceImpl(auth, members, events);
    private final User caller = User.builder().id(1L).build();
    private final Clan clan = Clan.builder().id(10L).owner(caller).build();
    private final FamilyTree tree = FamilyTree.builder().id(20L).clan(clan).build();
    private FamilyMember member;
    private FamilyMember related;
    private Event event;

    @BeforeEach
    void setup() {
        member = FamilyMember.builder().id(30L).familyTree(tree).fullName("Nguyễn Văn Kiểm Thử")
                .visibility(GenealogyVisibility.MEMBERS_ONLY).deathAnniversary(GenealogyDate.exact(LocalDate.of(2000, 6, 15))).build();
        member.getDeathAnniversary().setYear(null);
        related = FamilyMember.builder().id(30L).familyTree(tree).visibility(GenealogyVisibility.MEMBERS_ONLY).build();
        event = Event.builder().id(40L).clan(clan).relatedMember(related).status(EventStatus.PUBLISHED)
                .occurrenceKey("anniversary:30:2026:false").occurrenceYear(2026).occurrenceLeapMonth(false).build();
        when(auth.caller(1L)).thenReturn(caller);
        when(auth.clan(10L)).thenReturn(clan);
        when(members.findAll(anySpecification())).thenReturn(List.of(member));
        when(events.findOccurrenceCandidates(eq(10L), any(), any())).thenReturn(List.of(event));
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-clan", "other-clan", "draft", "no-tree", "no-tree-clan", "other-tree-clan", "erasure", "removed",
            "private", "archived", "merged", "location-no-clan", "location-other-clan", "location-private"})
    void aDirectorySlotDoesNotDiscloseAnEventWhoseCurrentRelatedResourcesAreHidden(String defect) {
        change(defect);
        var row = service.list(1L, 10L, request(null, 0)).getContent().get(0);
        assertThat(row.memberId()).isEqualTo(30L);
        assertThat(row.creationStatus()).isEqualTo("NOT_VISIBLE_OR_NOT_CREATED");
        assertThat(row.eventId()).isNull();
        assertThat(row.eventStatus()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-clan", "other-clan", "no-tree", "no-tree-clan", "other-tree-clan", "erasure", "removed",
            "location-no-clan", "location-other-clan"})
    void eventManagementRightsDoNotBypassClanScopeOrErasureGuards(String defect) {
        when(auth.canManageEvents(caller, clan)).thenReturn(true);
        change(defect);
        assertThat(service.list(1L, 10L, request(null, 0)).getContent()).singleElement().satisfies(row -> {
            assertThat(row.eventId()).isNull();
            assertThat(row.creationStatus()).isEqualTo("NOT_VISIBLE_OR_NOT_CREATED");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"draft", "private", "archived", "merged", "location-private"})
    void eventManagersCanSeeManageableEventResourcesWithinTheSameClan(String resource) {
        when(auth.canManageEvents(caller, clan)).thenReturn(true);
        change(resource);
        assertVisible();
    }

    @ParameterizedTest
    @CsvSource({"PUBLISHED,PUBLIC", "PUBLISHED,MEMBERS_ONLY", "CANCELLED,PUBLIC", "CANCELLED,MEMBERS_ONLY"})
    void membersCanSeePublishedOrCancelledSlotsAtPublicOrMemberLocations(EventStatus status, LocationVisibility visibility) {
        event.setStatus(status);
        event.setLocation(Location.builder().clan(clan).visibility(visibility).build());
        assertVisible();
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-member", "no-year", "no-leap", "different-slot", "no-key", "different-key", "complete-fallback"})
    void matchingAVisibleEventRequiresEitherItsExactKeyOrACompleteMatchingSourceSlot(String shape) {
        if (shape.equals("no-member")) {
            event.setRelatedMember(null);
        } else if (shape.equals("no-year")) {
            event.setOccurrenceYear(null);
        } else if (shape.equals("no-leap")) {
            event.setOccurrenceLeapMonth(null);
        } else if (shape.equals("different-slot")) {
            event.setOccurrenceYear(2025);
        }
        event.setOccurrenceKey(shape.equals("different-key") ? "anniversary:99:2026:false" : null);
        if (shape.equals("different-key") || shape.equals("no-key") || shape.equals("complete-fallback")) {
            assertVisible();
        } else {
            assertThat(service.list(1L, 10L, request(null, 0)).getContent()).singleElement().satisfies(row -> assertThat(row.eventId()).isNull());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"null-source", "name-filter", "page-beyond-end", "month-filter"})
    void anEmptyDirectoryPageDoesNotQueryOrDiscloseCandidateEvents(String scenario) {
        if (scenario.equals("null-source")) {
            member.setDeathAnniversary(null);
        }
        var request = new AnniversaryDirectoryRequest(2026, scenario.equals("month-filter") ? 7 : null, null, null,
                scenario.equals("name-filter") ? "không tồn tại" : null, scenario.equals("page-beyond-end") ? 10 : 0, 20);
        assertThat(service.list(1L, 10L, request).getContent()).isEmpty();
        verify(events, never()).findOccurrenceCandidates(any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"nguyen van,true", "NGUYỄN,true", "khac,false"})
    void searchingUsesVietnameseNormalizationWithoutWideningEventVisibility(String search, boolean found) {
        var result = service.list(1L, 10L, request(search, 0));
        assertThat(result.getTotalElements()).isEqualTo(found ? 1 : 0);
        if (found) {
            assertThat(result.getContent().get(0).eventId()).isEqualTo(40L);
        }
        verify(auth).requireRead(caller, clan);
    }

    @ParameterizedTest
    @CsvSource({"1900,1,15", "2026,1,15", "2026,12,15"})
    void lunarRowsRemainInsideTheRequestedSolarYearIncludingThePreviousLunarYear(int year, int month, int day) {
        var source = GenealogyDate.exact(LocalDate.of(1800, month, day));
        source.setCalendar(GenealogyCalendar.LUNAR);
        source.setYear(null);
        member.setDeathAnniversary(source);
        when(events.findOccurrenceCandidates(eq(10L), any(), any())).thenReturn(List.of());
        var result = service.list(1L, 10L, new AnniversaryDirectoryRequest(year, null, null, null, null, 0, 20));
        assertThat(result.getContent()).isNotEmpty().allSatisfy(row -> {
            assertThat(row.solarDate().getYear()).isEqualTo(year);
            assertThat(row.occurrenceYear()).isBetween(year - 1, year);
            assertThat(row.eventId()).isNull();
        });
    }

    private void assertVisible() {
        assertThat(service.list(1L, 10L, request(null, 0)).getContent()).singleElement().satisfies(row -> {
            assertThat(row.eventId()).isEqualTo(40L);
            assertThat(row.eventStatus()).isEqualTo(event.getStatus());
            assertThat(row.creationStatus()).isEqualTo("CREATED");
        });
    }

    private AnniversaryDirectoryRequest request(String search, int page) {
        return new AnniversaryDirectoryRequest(2026, null, null, null, search, page, 20);
    }

    private void change(String defect) {
        switch (defect) {
            case "no-clan" -> event.setClan(null);
            case "other-clan" -> event.setClan(Clan.builder().id(99L).build());
            case "draft" -> event.setStatus(EventStatus.DRAFT);
            case "no-tree" -> related.setFamilyTree(null);
            case "no-tree-clan" -> related.setFamilyTree(FamilyTree.builder().id(99L).build());
            case "other-tree-clan" -> related.setFamilyTree(FamilyTree.builder().id(99L).clan(Clan.builder().id(99L).build()).build());
            case "erasure" -> related.setErasurePending(true);
            case "removed" -> related.setDirectIdentifiersRemoved(true);
            case "private" -> related.setVisibility(GenealogyVisibility.RESTRICTED);
            case "archived" -> related.setArchived(true);
            case "merged" -> related.setMergedInto(FamilyMember.builder().id(99L).build());
            case "location-no-clan" -> event.setLocation(Location.builder().visibility(LocationVisibility.PUBLIC).build());
            case "location-other-clan" -> event.setLocation(Location.builder().clan(Clan.builder().id(99L).build()).visibility(LocationVisibility.PUBLIC).build());
            case "location-private" -> event.setLocation(Location.builder().clan(clan).visibility(LocationVisibility.PRIVATE).build());
            default -> throw new IllegalArgumentException(defect);
        }
    }

    @SuppressWarnings("unchecked")
    private Specification<FamilyMember> anySpecification() {
        return any(Specification.class);
    }
}

