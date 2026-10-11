package com.company.project.module.event.dto;

import com.company.project.module.event.dto.request.CreateEventRequest;
import com.company.project.module.event.dto.request.EventVersionRequest;
import com.company.project.module.event.dto.request.UpdateEventRequest;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.exception.EventException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EventRequestTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void createKeepsTypedFieldsAndNormalizesText() throws Exception {
        var request = CreateEventRequest.fromJson(json.readTree("""
                {"name":"  Clan meeting  ","description":"  Agenda\\nDetails  ",
                 "type":"CLAN_MEETING","startTime":"2026-11-15T09:00:00",
                 "endTime":"2026-11-15T11:00:00","relatedMemberId":7,"locationId":9}
                """));

        assertThat(request.name()).isEqualTo("Clan meeting");
        assertThat(request.description()).isEqualTo("Agenda\nDetails");
        assertThat(request.type()).isEqualTo(EventType.CLAN_MEETING);
        assertThat(request.startTime()).isEqualTo(LocalDateTime.of(2026, 11, 15, 9, 0));
        assertThat(request.endTime()).isEqualTo(LocalDateTime.of(2026, 11, 15, 11, 0));
        assertThat(request.relatedMemberId()).isEqualTo(7L);
        assertThat(request.locationId()).isEqualTo(9L);
    }

    @Test
    void omittedCreateTypeDefaultsToOtherAndDraftCanHaveNoTime() throws Exception {
        var request = CreateEventRequest.fromJson(json.readTree("{\"name\":\"x\"}"));

        assertThat(request.type()).isEqualTo(EventType.OTHER);
        assertThat(request.startTime()).isNull();
        assertThat(request.endTime()).isNull();
        assertThat(request.description()).isNull();
        assertThat(request.relatedMemberId()).isNull();
        assertThat(request.locationId()).isNull();
    }

    @Test
    void unicodeNamesAndNullableDescriptionArePreservedWithoutInventingData() {
        var body = json.createObjectNode().put("name", "  \u0110\u1ed7  ").put("description", " \t\n ");
        var request = CreateEventRequest.fromJson(body);

        assertThat(request.name()).isEqualTo("\u0110\u1ed7");
        assertThat(request.description()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "null", "[]", "1", "true", "\"text\"", "{\"name\":null}",
            "{\"name\":\" \"}", "{\"name\":1}", "{\"description\":\"only\"}"})
    void createRejectsMissingOrWrongNameAndWrongBody(String body) throws Exception {
        JsonNode node = json.readTree(body);
        invalid(() -> CreateEventRequest.fromJson(node));
    }

    @ParameterizedTest
    @ValueSource(strings = {"clanId", "organizerId", "status", "version", "expectedVersion",
            "visibility", "timeZone", "recurrence", "mediaAssetIds", "donationIds", "notificationRules"})
    void createRejectsUnknownAndServerManagedFieldsWithoutEchoingThem(String field) {
        var body = json.createObjectNode().put("name", "Fixture").put(field, "SENSITIVE_MARKER");
        invalid(() -> CreateEventRequest.fromJson(body));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"type\":null}", "{\"type\":true}", "{\"type\":1}",
            "{\"type\":\"other\"}", "{\"type\":\"\"}", "{\"type\":\"OTHER \"}",
            "{\"description\":1}", "{\"description\":{}}", "{\"description\":[]}",
            "{\"startTime\":1}", "{\"endTime\":true}"})
    void createRejectsJsonCoercionAndInvalidType(String fields) throws Exception {
        var body = (ObjectNode) json.readTree(fields);
        body.put("name", "Fixture");
        invalid(() -> CreateEventRequest.fromJson(body));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-02-30T09:00:00", "2026-11-15T24:00:00", "2026-11-15T09:00",
            "2026-11-15T09:00:00Z", "2026-11-15T09:00:00+07:00", "2026-11-15T09:00:00.000",
            "2026-11-15 09:00:00", "0000-01-01T09:00:00", "+10000-01-01T09:00:00",
            "2026-1-01T09:00:00", "2026-11-15T09:00:60", "", " 2026-11-15T09:00:00"})
    void timestampRequiresExactCivilTimeWithoutNormalization(String value) {
        var body = json.createObjectNode().put("name", "Fixture").put("startTime", value);
        invalid(() -> CreateEventRequest.fromJson(body));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "true", "\"7\"", "1.0", "[]", "{}", "9223372036854775808"})
    void referencesRequirePositiveLongWithoutCoercion(String value) throws Exception {
        JsonNode id = json.readTree(value);
        for (String field : new String[]{"relatedMemberId", "locationId"}) {
            var body = json.createObjectNode().put("name", "Fixture");
            body.set(field, id);
            invalid(() -> CreateEventRequest.fromJson(body));
        }
    }

    @Test
    void textLengthsAndControlCharactersAreValidatedWithoutTruncation() {
        assertThat(CreateEventRequest.fromJson(json.createObjectNode().put("name", "x".repeat(255)))
                .name()).hasSize(255);
        invalid(() -> CreateEventRequest.fromJson(json.createObjectNode().put("name", "x".repeat(256))));
        invalid(() -> CreateEventRequest.fromJson(json.createObjectNode().put("name", "\nFixture")));
        invalid(() -> CreateEventRequest.fromJson(json.createObjectNode().put("name", "Fixture\u0000")));
        invalid(() -> CreateEventRequest.fromJson(json.createObjectNode().put("name", "\u00a0")));
        var description = json.createObjectNode().put("name", "Fixture").put("description", "x".repeat(5000));
        assertThat(CreateEventRequest.fromJson(description).description()).hasSize(5000);
        description.put("description", "x".repeat(5001));
        invalid(() -> CreateEventRequest.fromJson(description));
        description.put("description", "Fixture\u0000");
        invalid(() -> CreateEventRequest.fromJson(description));
    }

    @Test
    void createRejectsEndWithoutStartOrNonIncreasingRange() throws Exception {
        invalid(() -> CreateEventRequest.fromJson(json.readTree(
                "{\"name\":\"Fixture\",\"endTime\":\"2026-11-15T09:00:00\"}")));
        for (String end : new String[]{"2026-11-15T09:00:00", "2026-11-15T08:00:00"}) {
            var body = json.createObjectNode().put("name", "Fixture")
                    .put("startTime", "2026-11-15T09:00:00").put("endTime", end);
            invalid(() -> CreateEventRequest.fromJson(body));
        }
    }

    @Test
    void patchSeparatesOmissionAndExplicitNullAndCopiesScalarValues() throws Exception {
        var body = (ObjectNode) json.readTree(
                "{\"expectedVersion\":3,\"description\":null,\"locationId\":null}");
        var request = UpdateEventRequest.fromJson(body);
        body.put("expectedVersion", 99).put("description", "Changed after parsing");

        assertThat(request.expectedVersion()).isEqualTo(3);
        assertThat(request.nameProvided()).isFalse();
        assertThat(request.typeProvided()).isFalse();
        assertThat(request.startTimeProvided()).isFalse();
        assertThat(request.relatedMemberIdProvided()).isFalse();
        assertThat(request.descriptionProvided()).isTrue();
        assertThat(request.description()).isNull();
        assertThat(request.locationIdProvided()).isTrue();
        assertThat(request.locationId()).isNull();
    }

    @Test
    void patchCanChangeOnlyOneEndpointBeforeMergingStoredValues() throws Exception {
        var request = UpdateEventRequest.fromJson(json.readTree(
                "{\"expectedVersion\":0,\"endTime\":\"2026-11-15T11:00:00\"}"));

        assertThat(request.startTimeProvided()).isFalse();
        assertThat(request.endTimeProvided()).isTrue();
        assertThat(request.endTime()).isEqualTo(LocalDateTime.of(2026, 11, 15, 11, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "-1", "true", "\"0\"", "0.0", "9223372036854775808"})
    void versionIsRequiredNonnegativeLongForPatchAndCommands(String value) throws Exception {
        var body = json.createObjectNode().put("name", "Fixture");
        body.set("expectedVersion", json.readTree(value));
        invalid(() -> UpdateEventRequest.fromJson(body));
        body.remove("name");
        invalid(() -> EventVersionRequest.fromJson(body));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "null", "[]", "{\"expectedVersion\":0}",
            "{\"name\":\"Fixture\"}", "{\"expectedVersion\":0,\"status\":\"PUBLISHED\"}",
            "{\"expectedVersion\":0,\"name\":null}", "{\"expectedVersion\":0,\"type\":null}",
            "{\"expectedVersion\":0,\"type\":\"other\"}", "{\"expectedVersion\":0,\"name\":false}"})
    void patchRejectsInvalidFieldsAndNoChange(String body) throws Exception {
        JsonNode node = json.readTree(body);
        invalid(() -> UpdateEventRequest.fromJson(node));
    }

    @Test
    void versionOnlyCommandsAcceptZeroAndLongMaxButRejectExtraFields() throws Exception {
        assertThat(EventVersionRequest.fromJson(json.readTree("{\"expectedVersion\":0}"))
                .expectedVersion()).isZero();
        assertThat(EventVersionRequest.fromJson(json.readTree(
                "{\"expectedVersion\":9223372036854775807}"))
                .expectedVersion()).isEqualTo(Long.MAX_VALUE);
        invalid(() -> EventVersionRequest.fromJson(json.readTree(
                "{\"expectedVersion\":0,\"name\":\"Extra\"}")));
        invalid(() -> EventVersionRequest.fromJson(json.readTree("{}")));
    }

    private void invalid(Executable action) {
        EventException error = assertThrows(EventException.class, action);
        assertThat(error.getErrorCode()).isEqualTo("INVALID_EVENT_REQUEST");
        assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(error.getMessage()).isEqualTo("Invalid event request");
    }
}
