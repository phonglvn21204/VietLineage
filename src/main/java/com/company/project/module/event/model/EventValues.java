package com.company.project.module.event.model;

import com.company.project.module.event.enums.EventType;

import java.time.LocalDateTime;

/** Scalar values for validating a merged candidate without mutating a managed entity. */
public record EventValues(
        String name,
        String description,
        EventType type,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Long relatedMemberId,
        Long locationId) {
}
