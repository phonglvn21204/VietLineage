package com.company.project.module.event.dto.response;

import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.support.EventValidation;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record EventResponse(
        Long id,
        Long clanId,
        Long organizerId,
        String name,
        String description,
        EventType type,
        EventStatus status,
        @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDateTime startTime,
        @JsonFormat(shape = JsonFormat.Shape.STRING) LocalDateTime endTime,
        Long relatedMemberId,
        Long relatedTreeId,
        Long locationId,
        long version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Long responsibleUserId,
        String responsibleName,
        Long branchId) {
    public EventResponse(Long id, Long clanId, Long organizerId, String name, String description,
            EventType type, EventStatus status, LocalDateTime startTime, LocalDateTime endTime,
            Long relatedMemberId, Long relatedTreeId, Long locationId, long version,
            LocalDateTime createdAt, LocalDateTime updatedAt, Long responsibleUserId, String responsibleName) {
        this(id, clanId, organizerId, name, description, type, status, startTime, endTime,
                relatedMemberId, relatedTreeId, locationId, version, createdAt, updatedAt, responsibleUserId, responsibleName, null);
    }
    public EventResponse(Long id, Long clanId, Long organizerId, String name, String description,
            EventType type, EventStatus status, LocalDateTime startTime, LocalDateTime endTime,
            Long relatedMemberId, Long relatedTreeId, Long locationId, long version,
            LocalDateTime createdAt, LocalDateTime updatedAt) {
        this(id, clanId, organizerId, name, description, type, status, startTime, endTime,
                relatedMemberId, relatedTreeId, locationId, version, createdAt, updatedAt, null, null);
    }
    public String getTimeZone() {
        return EventValidation.TIME_ZONE;
    }
}
