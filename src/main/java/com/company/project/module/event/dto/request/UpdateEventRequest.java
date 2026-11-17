package com.company.project.module.event.dto.request;

import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.support.EventJsonInput;
import com.company.project.module.event.support.EventValidation;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDateTime;
import java.util.Set;

public record UpdateEventRequest(
        long expectedVersion,
        boolean nameProvided, String name,
        boolean descriptionProvided, String description,
        boolean typeProvided, EventType type,
        boolean startTimeProvided, LocalDateTime startTime,
        boolean endTimeProvided, LocalDateTime endTime,
        boolean relatedMemberIdProvided, Long relatedMemberId,
        boolean locationIdProvided, Long locationId,
        boolean responsibleUserIdProvided, Long responsibleUserId) {
    public UpdateEventRequest(long expectedVersion, boolean nameProvided, String name,
            boolean descriptionProvided, String description, boolean typeProvided, EventType type,
            boolean startTimeProvided, LocalDateTime startTime, boolean endTimeProvided, LocalDateTime endTime,
            boolean relatedMemberIdProvided, Long relatedMemberId, boolean locationIdProvided, Long locationId) {
        this(expectedVersion, nameProvided, name, descriptionProvided, description, typeProvided, type,
                startTimeProvided, startTime, endTimeProvided, endTime, relatedMemberIdProvided, relatedMemberId,
                locationIdProvided, locationId, false, null);
    }
    private static final Set<String> ALLOWED = Set.of(
            "expectedVersion", "name", "description", "type", "startTime", "endTime",
            "relatedMemberId", "locationId", "responsibleUserId");

    public UpdateEventRequest {
        EventValidation.version(expectedVersion);
        if (!nameProvided && !descriptionProvided && !typeProvided && !startTimeProvided
                && !endTimeProvided && !relatedMemberIdProvided && !locationIdProvided && !responsibleUserIdProvided) {
            throw EventException.invalidRequest();
        }
        if (nameProvided) {
            name = EventValidation.name(name);
        }
        if (descriptionProvided) {
            description = EventValidation.description(description);
        }
        if (typeProvided) {
            type = EventValidation.type(type);
        }
        EventValidation.date(startTime);
        EventValidation.date(endTime);
        EventValidation.referenceId(relatedMemberId);
        EventValidation.referenceId(locationId);
        EventValidation.referenceId(responsibleUserId);
    }

    public static UpdateEventRequest fromJson(JsonNode body) {
        EventJsonInput.object(body, ALLOWED, 2);
        return new UpdateEventRequest(
                EventJsonInput.version(body),
                body.has("name"), EventJsonInput.text(body, "name"),
                body.has("description"), EventJsonInput.text(body, "description"),
                body.has("type"), EventJsonInput.type(body, null),
                body.has("startTime"), EventJsonInput.date(body, "startTime"),
                body.has("endTime"), EventJsonInput.date(body, "endTime"),
                body.has("relatedMemberId"), EventJsonInput.referenceId(body, "relatedMemberId"),
                body.has("locationId"), EventJsonInput.referenceId(body, "locationId"),
                body.has("responsibleUserId"), EventJsonInput.referenceId(body, "responsibleUserId"));
    }
}
