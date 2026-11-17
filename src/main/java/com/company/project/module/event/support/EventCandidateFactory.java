package com.company.project.module.event.support;

import com.company.project.module.event.dto.request.CreateEventRequest;
import com.company.project.module.event.dto.request.UpdateEventRequest;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.model.EventValues;

public final class EventCandidateFactory {
    private EventCandidateFactory() {
    }

    public static EventValues create(CreateEventRequest request) {
        if (request == null) {
            throw EventException.invalidRequest();
        }
        return validate(new EventValues(
                request.name(), request.description(), request.type(), request.startTime(),
                request.endTime(), request.relatedMemberId(), request.locationId(), request.responsibleUserId()), EventStatus.DRAFT);
    }

    public static EventValues merge(
            EventValues current, UpdateEventRequest request, EventStatus status) {
        if (current == null || request == null) {
            throw EventException.invalidRequest();
        }
        return validate(new EventValues(
                request.nameProvided() ? request.name() : current.name(),
                request.descriptionProvided() ? request.description() : current.description(),
                request.typeProvided() ? request.type() : current.type(),
                request.startTimeProvided() ? request.startTime() : current.startTime(),
                request.endTimeProvided() ? request.endTime() : current.endTime(),
                request.relatedMemberIdProvided() ? request.relatedMemberId() : current.relatedMemberId(),
                request.locationIdProvided() ? request.locationId() : current.locationId(),
                request.responsibleUserIdProvided() ? request.responsibleUserId() : current.responsibleUserId()), status);
    }

    public static EventValues validate(EventValues candidate, EventStatus status) {
        if (candidate == null || status == null) {
            throw EventException.invalidRequest();
        }
        EventValidation.times(candidate.startTime(), candidate.endTime());
        if (status != EventStatus.DRAFT && candidate.startTime() == null) {
            throw EventException.invalidRequest();
        }
        return new EventValues(
                EventValidation.name(candidate.name()),
                EventValidation.description(candidate.description()),
                EventValidation.type(candidate.type()),
                candidate.startTime(), candidate.endTime(),
                EventValidation.referenceId(candidate.relatedMemberId()),
                EventValidation.referenceId(candidate.locationId()), EventValidation.referenceId(candidate.responsibleUserId()));
    }
}
