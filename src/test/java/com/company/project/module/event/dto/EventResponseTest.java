package com.company.project.module.event.dto;

import com.company.project.module.event.dto.response.EventResponse;
import com.company.project.module.event.dto.response.EventSummaryResponse;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

class EventResponseTest {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private final LocalDateTime start = LocalDateTime.of(2026, 11, 15, 9, 0);

    @Test
    void detailHasOnlyScalarContractFieldsAndFixedVietnamZone() {
        JsonNode node = json.valueToTree(new EventResponse(
                1L, 2L, 3L, "Fixture", "Description", EventType.CLAN_MEETING,
                EventStatus.PUBLISHED, start, start.plusHours(1), 4L, 5L, 6L, 7,
                start.minusDays(1), start.minusHours(1)));

        assertThat(fields(node)).containsExactlyInAnyOrder(
                "id", "clanId", "organizerId", "name", "description", "type", "status",
                "startTime", "endTime", "timeZone", "relatedMemberId", "relatedTreeId",
                "locationId", "version", "createdAt", "updatedAt");
        assertThat(node.path("startTime").asText()).isEqualTo("2026-11-15T09:00:00");
        assertThat(node.path("endTime").asText()).isEqualTo("2026-11-15T10:00:00");
        assertThat(node.path("timeZone").asText()).isEqualTo("Asia/Ho_Chi_Minh");
        assertThat(node.path("version").asLong()).isEqualTo(7);
    }

    @Test
    void summaryDoesNotExposeDescriptionProfilesOrDependentCollections() {
        JsonNode node = json.valueToTree(new EventSummaryResponse(
                1L, 2L, 3L, "Fixture", EventType.MEMORIAL, EventStatus.CANCELLED,
                start, start.plusHours(1), 4L, 5L, 6L, 7, start, start));

        assertThat(fields(node)).containsExactlyInAnyOrder(
                "id", "clanId", "organizerId", "name", "type", "status", "startTime",
                "endTime", "timeZone", "relatedMemberId", "relatedTreeId", "locationId",
                "version", "createdAt", "updatedAt");
        assertThat(fields(node)).doesNotContain("description", "email", "phone", "organizer",
                "relatedMember", "location", "mediaAssets", "donations", "notificationRules");
    }

    @Test
    void nullableFieldsAreOmittedButZeroVersionAndTimeZoneRemain() {
        JsonNode node = json.valueToTree(new EventResponse(
                1L, 2L, null, "Fixture", null, EventType.OTHER, EventStatus.DRAFT,
                null, null, null, null, null, 0, null, null));

        assertThat(fields(node)).containsExactlyInAnyOrder(
                "id", "clanId", "name", "type", "status", "version", "timeZone");
        assertThat(node.path("version").asLong()).isZero();
    }

    @Test
    void serializationDoesNotConvertCivilTimeThroughObjectMapperTimezone() {
        var response = new EventResponse(1L, 2L, null, "Fixture", null, EventType.OTHER,
                EventStatus.PUBLISHED, start, null, null, null, null, 0, null, null);
        for (String zone : new String[]{"UTC", "America/New_York", "Asia/Ho_Chi_Minh"}) {
            json.setTimeZone(TimeZone.getTimeZone(zone));
            JsonNode node = json.valueToTree(response);
            assertThat(node.path("startTime").asText()).isEqualTo("2026-11-15T09:00:00");
            assertThat(node.path("timeZone").asText()).isEqualTo("Asia/Ho_Chi_Minh");
        }
    }

    @Test
    void legacySubsecondPrecisionIsNotSilentlyTruncatedInResponses() {
        LocalDateTime precise = start.withNano(123456000);
        JsonNode detail = json.valueToTree(new EventResponse(
                1L, 2L, null, "Fixture", null, EventType.OTHER, EventStatus.DRAFT,
                precise, null, null, null, null, 0, null, null));
        JsonNode summary = json.valueToTree(new EventSummaryResponse(
                1L, 2L, null, "Fixture", EventType.OTHER, EventStatus.DRAFT,
                precise, null, null, null, null, 0, null, null));

        assertThat(detail.path("startTime").asText()).isEqualTo("2026-11-15T09:00:00.123456");
        assertThat(summary.path("startTime").asText()).isEqualTo("2026-11-15T09:00:00.123456");
    }

    private List<String> fields(JsonNode node) {
        var fields = new ArrayList<String>();
        node.fieldNames().forEachRemaining(fields::add);
        return fields;
    }
}
