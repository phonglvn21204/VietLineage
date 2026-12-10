package com.company.project.module.event.dto.request;

import com.company.project.module.event.enums.RecurrenceEndCondition;
import com.company.project.module.event.enums.RecurrencePattern;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.support.EventJsonInput;
import com.company.project.module.event.support.RecurrenceSchedule;
import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Set;

public record RecurrenceRequest(CreateEventRequest event, RecurrenceSchedule schedule,
        LocalDate through, Integer durationMinutes) {
    public static RecurrenceRequest fromJson(JsonNode body) {
        EventJsonInput.object(body, Set.of("event", "pattern", "interval", "endCondition", "untilDate",
                "maxOccurrences", "leapPolicy", "day30Policy", "through"), 1);
        var event = CreateEventRequest.fromJson(body.get("event"));
        // Template references need lifecycle/erasure integration before they can be persisted safely.
        if (event.startTime() == null || event.relatedMemberId() != null
                || event.locationId() != null || event.responsibleUserId() != null) {
            throw EventException.invalidRequest();
        }
        Integer duration = null;
        if (event.endTime() != null) {
            long seconds = Duration.between(event.startTime(), event.endTime()).getSeconds();
            if (seconds < 60 || seconds > 43200L * 60 || seconds % 60 != 0) {
                throw EventException.invalidRequest();
            }
            duration = (int) (seconds / 60);
        }
        Integer interval = integer(body, "interval");
        if (interval == null) throw EventException.invalidRequest();
        var schedule = new RecurrenceSchedule(event.startTime().toLocalDate(),
                enumValue(body, "pattern", RecurrencePattern.class), interval,
                enumValue(body, "endCondition", RecurrenceEndCondition.class), date(body, "untilDate"),
                integer(body, "maxOccurrences"), enumValue(body, "leapPolicy", AnniversaryLeapPolicy.class),
                enumValue(body, "day30Policy", AnniversaryDay30Policy.class));
        LocalDate through = date(body, "through");
        schedule.next(0, through);
        return new RecurrenceRequest(event, schedule, through, duration);
    }

    public static LocalDate date(JsonNode body, String field) {
        String value = EventJsonInput.text(body, field);
        if (value == null) return null;
        try {
            if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw EventException.invalidRequest();
            return LocalDate.parse(value);
        } catch (DateTimeException ex) {
            throw EventException.invalidRequest();
        }
    }

    private static Integer integer(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) return null;
        if (!value.isIntegralNumber() || !value.canConvertToInt()) throw EventException.invalidRequest();
        return value.intValue();
    }

    private static <T extends Enum<T>> T enumValue(JsonNode body, String field, Class<T> type) {
        String value = EventJsonInput.text(body, field);
        if (value == null) return null;
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException ex) {
            throw EventException.invalidRequest();
        }
    }
}
