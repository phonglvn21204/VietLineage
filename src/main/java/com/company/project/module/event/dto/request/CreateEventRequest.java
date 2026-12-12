package com.company.project.module.event.dto.request;

import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.support.EventJsonInput;
import com.company.project.module.event.support.EventValidation;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDateTime;
import java.util.Set;

public record CreateEventRequest(
        String name,
        String description,
        EventType type,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Long relatedMemberId,
        Long locationId,
        Long responsibleUserId,
        Long branchId) {
    public CreateEventRequest(String name, String description, EventType type, LocalDateTime startTime,
            LocalDateTime endTime, Long relatedMemberId, Long locationId, Long responsibleUserId) {
        this(name, description, type, startTime, endTime, relatedMemberId, locationId, responsibleUserId, null);
    }
    public CreateEventRequest(String name, String description, EventType type, LocalDateTime startTime,
            LocalDateTime endTime, Long relatedMemberId, Long locationId) {
        this(name, description, type, startTime, endTime, relatedMemberId, locationId, null);
    }
    private static final Set<String> ALLOWED = Set.of(
            "name", "description", "type", "startTime", "endTime", "relatedMemberId", "locationId", "responsibleUserId", "branchId");

    public CreateEventRequest {
        name = EventValidation.name(name);
        description = EventValidation.description(description);
        type = EventValidation.type(type);
        relatedMemberId = EventValidation.referenceId(relatedMemberId);
        locationId = EventValidation.referenceId(locationId);
        responsibleUserId = EventValidation.referenceId(responsibleUserId);
        branchId = EventValidation.referenceId(branchId);
        EventValidation.times(startTime, endTime);
    }

    public static CreateEventRequest fromJson(JsonNode body) {
        EventJsonInput.object(body, ALLOWED, 1);
        return new CreateEventRequest(
                EventJsonInput.text(body, "name"),
                EventJsonInput.text(body, "description"),
                EventJsonInput.type(body, EventType.OTHER),
                EventJsonInput.date(body, "startTime"),
                EventJsonInput.date(body, "endTime"),
                EventJsonInput.referenceId(body, "relatedMemberId"),
                EventJsonInput.referenceId(body, "locationId"), EventJsonInput.referenceId(body, "responsibleUserId"), EventJsonInput.referenceId(body, "branchId"));
    }
}
