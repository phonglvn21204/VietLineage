package com.company.project.module.event.support;

import com.company.project.module.event.dto.request.CreateEventRequest;
import com.company.project.module.event.dto.request.UpdateEventRequest;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.model.EventValues;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EventCandidateFactoryTest {
    private final ObjectMapper json = new ObjectMapper();
    private final LocalDateTime start = LocalDateTime.of(2026, 11, 15, 9, 0);

    @Test
    void createCandidateMatchesNormalizedRequest() throws Exception {
        var request = CreateEventRequest.fromJson(json.readTree("{\"name\":\" Fixture \"}"));
        var candidate = EventCandidateFactory.create(request);

        assertThat(candidate.name()).isEqualTo("Fixture");
        assertThat(candidate.type()).isEqualTo(EventType.OTHER);
        assertThat(candidate.startTime()).isNull();
    }

    @Test
    void patchOmissionKeepsValuesAndNullClearsOnlySuppliedFields() throws Exception {
        var current = values();
        var patch = UpdateEventRequest.fromJson(json.readTree(
                "{\"expectedVersion\":0,\"description\":null,\"locationId\":null}"));
        var candidate = EventCandidateFactory.merge(current, patch, EventStatus.DRAFT);

        assertThat(candidate.name()).isEqualTo(current.name());
        assertThat(candidate.startTime()).isEqualTo(current.startTime());
        assertThat(candidate.relatedMemberId()).isEqualTo(7L);
        assertThat(candidate.description()).isNull();
        assertThat(candidate.locationId()).isNull();
        assertThat(current.description()).isEqualTo("Original");
        assertThat(current.locationId()).isEqualTo(9L);
    }

    @Test
    void mergedRangeIsValidatedBeforeAnyStoredValuesChange() throws Exception {
        var current = values();
        var patch = UpdateEventRequest.fromJson(json.readTree(
                "{\"expectedVersion\":0,\"name\":\"Changed\",\"endTime\":\"2026-11-15T08:00:00\"}"));

        assertThrows(EventException.class,
                () -> EventCandidateFactory.merge(current, patch, EventStatus.DRAFT));
        assertThat(current.name()).isEqualTo("Fixture");
        assertThat(current.endTime()).isEqualTo(start.plusHours(1));
    }

    @Test
    void partialRangePatchUsesStoredOtherEndpoint() throws Exception {
        var patch = UpdateEventRequest.fromJson(json.readTree(
                "{\"expectedVersion\":0,\"endTime\":\"2026-11-15T11:00:00\"}"));
        var candidate = EventCandidateFactory.merge(values(), patch, EventStatus.PUBLISHED);

        assertThat(candidate.startTime()).isEqualTo(start);
        assertThat(candidate.endTime()).isEqualTo(start.plusHours(2));
    }

    @Test
    void draftCanClearBothDatesButPublishedCannotLoseStart() throws Exception {
        var patch = UpdateEventRequest.fromJson(json.readTree(
                "{\"expectedVersion\":0,\"startTime\":null,\"endTime\":null}"));
        assertThat(EventCandidateFactory.merge(values(), patch, EventStatus.DRAFT).startTime()).isNull();
        assertThrows(EventException.class,
                () -> EventCandidateFactory.merge(values(), patch, EventStatus.PUBLISHED));
    }

    @Test
    void storedLegacyRangeCanBeCorrectedWithoutFirstValidatingItsOldValues() throws Exception {
        var old = new EventValues("Fixture", null, EventType.OTHER, start, start.minusHours(1), null, null);
        var patch = UpdateEventRequest.fromJson(json.readTree(
                "{\"expectedVersion\":0,\"endTime\":\"2026-11-15T11:00:00\"}"));

        assertThat(EventCandidateFactory.merge(old, patch, EventStatus.DRAFT).endTime())
                .isEqualTo(start.plusHours(2));
        assertThat(old.endTime()).isEqualTo(start.minusHours(1));
    }

    @Test
    void validationRejectsProgrammaticPrecisionTypeAndReferenceBypasses() throws Exception {
        assertThrows(EventException.class, () -> EventCandidateFactory.validate(
                new EventValues("Fixture", null, EventType.OTHER, start.withNano(1), null, null, null),
                EventStatus.DRAFT));
        assertThrows(EventException.class, () -> EventCandidateFactory.validate(
                new EventValues("Fixture", null, null, start, null, null, null), EventStatus.DRAFT));
        assertThrows(EventException.class, () -> EventCandidateFactory.validate(
                new EventValues("Fixture", null, EventType.OTHER, start, null, -1L, null), EventStatus.DRAFT));
        assertThrows(EventException.class, () -> EventCandidateFactory.create(null));
        var unchanged = UpdateEventRequest.fromJson(json.readTree("{\"expectedVersion\":0,\"name\":\"Changed\"}"));
        assertThrows(EventException.class, () -> EventCandidateFactory.merge(null, unchanged, EventStatus.DRAFT));
        assertThrows(EventException.class, () -> EventCandidateFactory.merge(values(), null, EventStatus.DRAFT));
        assertThrows(EventException.class, () -> EventCandidateFactory.validate(null, EventStatus.DRAFT));
        assertThrows(EventException.class, () -> EventCandidateFactory.validate(values(), null));
    }

    @Test
    void civilTimeParsingDoesNotUseJvmTimezoneOrRejectHistoricalDate() throws Exception {
        TimeZone original = TimeZone.getDefault();
        try {
            for (String zone : new String[]{"UTC", "America/New_York", "Asia/Ho_Chi_Minh"}) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                var request = CreateEventRequest.fromJson(json.readTree(
                        "{\"name\":\"Fixture\",\"startTime\":\"1900-01-01T09:00:00\"}"));
                assertThat(EventCandidateFactory.create(request).startTime())
                        .isEqualTo(LocalDateTime.of(1900, 1, 1, 9, 0));
            }
            assertThat(EventValidation.TIME_ZONE).isEqualTo("Asia/Ho_Chi_Minh");
        } finally {
            TimeZone.setDefault(original);
        }
    }

    private EventValues values() {
        return new EventValues("Fixture", "Original", EventType.MEMORIAL, start, start.plusHours(1), 7L, 9L);
    }
}
