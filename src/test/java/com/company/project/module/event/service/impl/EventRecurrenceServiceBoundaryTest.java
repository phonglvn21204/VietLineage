package com.company.project.module.event.service.impl;

import com.company.project.common.time.BusinessTime;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.entity.EventRecurrenceSeries;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.enums.RecurrenceEndCondition;
import com.company.project.module.event.enums.RecurrencePattern;
import com.company.project.module.event.enums.RecurrenceSeriesStatus;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.repository.EventRecurrenceSeriesRepository;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.eventfinance.repository.EventFinancePlanRepository;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.location.entity.Location;
import com.company.project.module.user.entity.User;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Service decisions; repository locking is exercised separately by integration/native tests. */
class EventRecurrenceServiceBoundaryTest {
    private final EventAuthorization auth = mock(EventAuthorization.class);
    private final EventRecurrenceSeriesRepository series = mock(EventRecurrenceSeriesRepository.class);
    private final EventRepository events = mock(EventRepository.class);
    private final EventFinancePlanRepository plans = mock(EventFinancePlanRepository.class);
    private final EventRecurrenceServiceImpl service = new EventRecurrenceServiceImpl(auth, series, events, plans);
    private EventRecurrenceSeries entity;
    private LocalDate anchor;

    @BeforeEach
    void setup() {
        User caller = User.builder().id(1L).build();
        Clan clan = Clan.builder().id(2L).build();
        when(auth.caller(1L)).thenReturn(caller);
        when(auth.clan(2L)).thenReturn(clan);
        anchor = BusinessTime.nowVietnam().toLocalDate().plusDays(10);
        entity = EventRecurrenceSeries.builder().id(3L).clan(clan).name("Original")
                .description("Original description").eventType(EventType.CLAN_MEETING)
                .pattern(RecurrencePattern.WEEKLY).startDate(anchor).startTimeOfDay(LocalTime.of(8, 0))
                .endCondition(RecurrenceEndCondition.AFTER_COUNT).maxOccurrences(3)
                .durationMinutes(30).status(RecurrenceSeriesStatus.ACTIVE).generatedCount(1).build();
        when(series.lockScoped(3L, 2L)).thenReturn(Optional.of(entity));
        when(series.saveAndFlush(entity)).thenReturn(entity);
    }

    private Event occurrence() {
        return Event.builder().id(4L).clan(entity.getClan()).name("Original").description("Original description")
                .type(EventType.CLAN_MEETING).status(EventStatus.DRAFT).recurrenceSeries(entity).recurrenceIndex(0)
                .startTime(anchor.atTime(8, 0)).endTime(anchor.atTime(8, 30)).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ABSENT", "NO_START", "PAST", "PUBLISHED", "NO_INDEX", "RELATED_PERSON", "LOCATION", "RESPONSIBLE",
            "CUSTOM_NAME", "CUSTOM_DESCRIPTION", "CUSTOM_TYPE", "EXHAUSTED_INDEX", "CUSTOM_START", "CUSTOM_END",
            "DONATION", "REMINDER", "MEDIA", "FINANCE"})
    void editedOrReferencedOccurrencesArePreservedWhileSeriesDefaultsChange(String scenario) {
        Event row = occurrence();
        switch (scenario) {
            case "NO_START" -> row.setStartTime(null);
            case "PAST" -> row.setStartTime(BusinessTime.nowVietnam().minusDays(1));
            case "PUBLISHED" -> row.setStatus(EventStatus.PUBLISHED);
            case "NO_INDEX" -> row.setRecurrenceIndex(null);
            case "RELATED_PERSON" -> row.setRelatedMember(FamilyMember.builder().id(10L).build());
            case "LOCATION" -> row.setLocation(Location.builder().id(11L).build());
            case "RESPONSIBLE" -> row.setResponsibleUser(User.builder().id(12L).build());
            case "CUSTOM_NAME" -> row.setName("Edited name");
            case "CUSTOM_DESCRIPTION" -> row.setDescription("Edited description");
            case "CUSTOM_TYPE" -> row.setType(EventType.OTHER);
            case "EXHAUSTED_INDEX" -> row.setRecurrenceIndex(20);
            case "CUSTOM_START" -> row.setStartTime(anchor.atTime(8, 5));
            case "CUSTOM_END" -> row.setEndTime(anchor.atTime(8, 45));
            case "DONATION" -> when(events.countDonations(4L)).thenReturn(1L);
            case "REMINDER" -> when(events.countNotificationRules(4L)).thenReturn(1L);
            case "MEDIA" -> when(events.countMedia(4L)).thenReturn(1L);
            case "FINANCE" -> when(plans.existsByEventId(4L)).thenReturn(true);
            default -> { }
        }
        String oldName = row.getName();
        var oldStart = row.getStartTime();
        var oldEnd = row.getEndTime();
        when(events.futureRecurrenceIds(eq(2L), eq(3L), any(), any())).thenReturn(List.of(4L));
        when(events.findOneByIdAndClanId(4L, 2L)).thenReturn(scenario.equals("ABSENT") ? Optional.empty() : Optional.of(row));

        var result = service.editFuture(1L, 2L, 3L, 0, "New defaults", null, LocalTime.of(9, 0), null);

        assertThat(result.updatedDrafts()).isZero();
        assertThat(result.preservedOccurrences()).isEqualTo(1);
        assertThat(row.getName()).isEqualTo(oldName);
        assertThat(row.getStartTime()).isEqualTo(oldStart);
        assertThat(row.getEndTime()).isEqualTo(oldEnd);
        assertThat(entity.getName()).isEqualTo("New defaults");
        assertThat(entity.getDurationMinutes()).isNull();
        verify(events, never()).saveAllAndFlush(any());
    }

    @Test
    void unchangedDraftWithoutDurationCanReceiveANewDuration() {
        entity.setDurationMinutes(null);
        Event row = occurrence();
        row.setEndTime(null);
        when(events.futureRecurrenceIds(eq(2L), eq(3L), any(), any())).thenReturn(List.of(4L));
        when(events.findOneByIdAndClanId(4L, 2L)).thenReturn(Optional.of(row));
        var result = service.editFuture(1L, 2L, 3L, 0, "Next meeting", "Details", LocalTime.of(9, 15), 45);
        assertThat(result.updatedDrafts()).isEqualTo(1);
        assertThat(result.preservedOccurrences()).isZero();
        assertThat(row.getStartTime()).isEqualTo(anchor.atTime(9, 15));
        assertThat(row.getEndTime()).isEqualTo(anchor.atTime(10, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"NO_TIME", "NANOSECONDS", "ZERO_DURATION", "LONG_DURATION", "STOPPED", "STALE_VERSION", "ABSENT_SERIES", "TOO_MANY_ROWS"})
    void invalidFutureEditDoesNotMutateTheSeriesOrOccurrence(String scenario) {
        LocalTime time = LocalTime.of(9, 0);
        Integer duration = 30;
        long version = 0;
        switch (scenario) {
            case "NO_TIME" -> time = null;
            case "NANOSECONDS" -> time = time.withNano(1);
            case "ZERO_DURATION" -> duration = 0;
            case "LONG_DURATION" -> duration = 43201;
            case "STOPPED" -> entity.setStatus(RecurrenceSeriesStatus.STOPPED);
            case "STALE_VERSION" -> version = 1;
            case "ABSENT_SERIES" -> when(series.lockScoped(3L, 2L)).thenReturn(Optional.empty());
            case "TOO_MANY_ROWS" -> when(events.futureRecurrenceIds(eq(2L), eq(3L), any(), any()))
                    .thenReturn(Collections.nCopies(501, 4L));
            default -> throw new IllegalArgumentException(scenario);
        }
        LocalTime requestedTime = time;
        Integer requestedDuration = duration;
        long requestedVersion = version;
        Class<? extends Throwable> expected = scenario.equals("ABSENT_SERIES")
                ? ResourceNotFoundException.class : EventException.class;
        assertThatThrownBy(() -> service.editFuture(1L, 2L, 3L, requestedVersion, "New", null, requestedTime, requestedDuration))
                .isInstanceOf(expected);
        assertThat(entity.getName()).isEqualTo("Original");
        assertThat(entity.getStartTimeOfDay()).isEqualTo(LocalTime.of(8, 0));
        verify(series, never()).saveAndFlush(any());
        verify(events, never()).flush();
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "100001,20", "0,0", "0,101"})
    void invalidPagingNeverQueriesSeries(int page, int size) {
        assertThatThrownBy(() -> service.list(1L, 2L, page, size)).isInstanceOf(EventException.class);
        verify(series, never()).findByClanIdOrderByIdDesc(any(), any());
    }

    @Test
    void stoppedSeriesCannotGenerateAndStoppingAgainIsReadOnly() {
        entity.setStatus(RecurrenceSeriesStatus.STOPPED);
        assertThatThrownBy(() -> service.generate(1L, 2L, 3L, 0, anchor)).isInstanceOf(EventException.class);
        assertThat(service.stop(1L, 2L, 3L, 0).status()).isEqualTo(RecurrenceSeriesStatus.STOPPED);
        verify(series, never()).saveAndFlush(any());
        verifyNoInteractions(events, plans);
    }

    @Test
    void generationAdvancesCursorOnlyForPersistedOccurrences() {
        entity.setIntervalCount(1);
        when(events.saveAllAndFlush(any())).thenAnswer(call -> call.getArgument(0));

        var generated = service.generate(1L, 2L, 3L, 0, anchor.plusWeeks(2));

        assertThat(generated.eventIds()).hasSize(2);
        assertThat(entity.getGeneratedCount()).isEqualTo(3);
        verify(series).saveAndFlush(entity);

        var replay = service.generate(1L, 2L, 3L, 0, anchor.plusWeeks(2));
        assertThat(replay.eventIds()).isEmpty();
        assertThat(entity.getGeneratedCount()).isEqualTo(3);
    }
}
