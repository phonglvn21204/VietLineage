package com.company.project.module.event.dto.request;

import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.support.EventJsonInput;
import com.company.project.module.event.support.EventValidation;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.DateTimeException;
import java.time.LocalTime;
import java.util.Set;

public record GenerateAnniversaryRequest(
        int year, LocalTime time, String name, long expectedTreeVersion, long expectedMemberVersion, Long responsibleUserId) {
    public GenerateAnniversaryRequest(int year, LocalTime time, String name, long expectedTreeVersion, long expectedMemberVersion) {
        this(year, time, name, expectedTreeVersion, expectedMemberVersion, null);
    }
    public GenerateAnniversaryRequest {
        if (year < 1900 || year > 2098 || time == null || time.getNano() != 0
                || expectedTreeVersion < 0 || expectedMemberVersion < 0) {
            throw EventException.invalidRequest();
        }
        name = EventValidation.name(name);
        responsibleUserId = EventValidation.referenceId(responsibleUserId);
    }
    public static GenerateAnniversaryRequest fromJson(JsonNode body) {
        EventJsonInput.object(body, Set.of("year", "time", "name", "expectedTreeVersion", "expectedMemberVersion", "responsibleUserId"), 5);
        JsonNode year = body.get("year");
        if (year == null || !year.isInt() || year.intValue() < 1900 || year.intValue() > 2098) {
            throw EventException.invalidRequest();
        }
        String time = EventJsonInput.text(body, "time");
        if (time == null || !time.matches("[0-9]{2}:[0-9]{2}:[0-9]{2}")) {
            throw EventException.invalidRequest();
        }
        try {
            return new GenerateAnniversaryRequest(year.intValue(), LocalTime.parse(time),
                    EventValidation.name(EventJsonInput.text(body, "name")),
                    version(body, "expectedTreeVersion"), version(body, "expectedMemberVersion"), EventJsonInput.referenceId(body, "responsibleUserId"));
        } catch (DateTimeException ex) {
            throw EventException.invalidRequest();
        }
    }

    private static long version(JsonNode body, String key) {
        JsonNode value = body.get(key);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 0) {
            throw EventException.invalidRequest();
        }
        return value.longValue();
    }
}
