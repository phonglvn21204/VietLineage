package com.company.project.module.event.dto.request;

import com.company.project.module.event.exception.EventException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecurrenceRequestBoundaryTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private ObjectNode valid() throws Exception {
        return (ObjectNode) JSON.readTree("""
                {"event":{"name":"Synthetic recurring meeting","type":"CLAN_MEETING","startTime":"2030-01-01T08:00:00"},
                 "pattern":"WEEKLY","interval":1,"endCondition":"NEVER","through":"2030-02-01"}
                """);
    }

    @ParameterizedTest
    @ValueSource(strings = {"relatedMemberId", "locationId", "responsibleUserId"})
    void referenceBearingTemplatesAreRefused(String field) throws Exception {
        var body = valid();
        ((ObjectNode) body.get("event")).put(field, 1);
        assertThatThrownBy(() -> RecurrenceRequest.fromJson(body)).isInstanceOf(EventException.class);
    }

    static Stream<Arguments> badScalarFields() {
        return Stream.of(
                Arguments.of("interval", "null"), Arguments.of("interval", "1.5"),
                Arguments.of("interval", "2147483648"), Arguments.of("interval", "\"1\""),
                Arguments.of("pattern", "\"DAILY\""), Arguments.of("pattern", "null"),
                Arguments.of("endCondition", "\"FOREVER\""), Arguments.of("endCondition", "null"),
                Arguments.of("through", "\"2030-2-01\""), Arguments.of("through", "\"2030-02-30\""),
                Arguments.of("through", "42"), Arguments.of("through", "null"),
                Arguments.of("leapPolicy", "\"UNKNOWN_VALUE\""), Arguments.of("day30Policy", "\"UNKNOWN_VALUE\""));
    }

    @ParameterizedTest(name = "{0}={1}")
    @MethodSource("badScalarFields")
    void strictScalarAndDateShapesAreEnforced(String field, String raw) throws Exception {
        var body = valid();
        body.set(field, JSON.readTree(raw));
        assertThatThrownBy(() -> RecurrenceRequest.fromJson(body)).isInstanceOf(EventException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2030-01-01T08:00:59", "2030-01-01T08:01:01", "2030-01-31T08:01:00"})
    void durationMustBeWholeMinutesWithinThirtyDays(String end) throws Exception {
        var body = valid();
        ((ObjectNode) body.get("event")).put("endTime", end);
        assertThatThrownBy(() -> RecurrenceRequest.fromJson(body)).isInstanceOf(EventException.class);
    }

    @Test
    void optionalNullsAndDurationLimitsDoNotAlterTheTemplateStart() throws Exception {
        var body = valid();
        body.putNull("untilDate").putNull("maxOccurrences").putNull("leapPolicy").putNull("day30Policy");
        assertThat(RecurrenceRequest.fromJson(body).durationMinutes()).isNull();
        assertThat(RecurrenceRequest.date(body, "missing")).isNull();
        ((ObjectNode) body.get("event")).put("endTime", "2030-01-01T08:01:00");
        assertThat(RecurrenceRequest.fromJson(body).durationMinutes()).isEqualTo(1);
        ((ObjectNode) body.get("event")).put("endTime", "2030-01-31T08:00:00");
        var parsed = RecurrenceRequest.fromJson(body);
        assertThat(parsed.durationMinutes()).isEqualTo(43200);
        assertThat(parsed.schedule().start()).isEqualTo(LocalDate.of(2030, 1, 1));
    }

    @Test
    void absentStartOrIntervalCannotCreateASchedule() throws Exception {
        var withoutStart = valid();
        ((ObjectNode) withoutStart.get("event")).remove("startTime");
        assertThatThrownBy(() -> RecurrenceRequest.fromJson(withoutStart)).isInstanceOf(EventException.class);
        var body = valid();
        body.remove("interval");
        JsonNode withoutInterval = body;
        assertThatThrownBy(() -> RecurrenceRequest.fromJson(withoutInterval)).isInstanceOf(EventException.class);
    }
}
