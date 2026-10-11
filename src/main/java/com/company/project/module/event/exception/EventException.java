package com.company.project.module.event.exception;

import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class EventException extends BusinessException {
    public EventException(String errorCode, String message, HttpStatus httpStatus) {
        super(errorCode, message, httpStatus);
    }

    public static EventException invalidRequest() {
        return new EventException(
                "INVALID_EVENT_REQUEST", "Invalid event request", HttpStatus.BAD_REQUEST);
    }

    public static EventException invalidReference() {
        return new EventException(
                "INVALID_EVENT_REFERENCE", "Invalid event reference", HttpStatus.BAD_REQUEST);
    }

    public static EventException versionConflict() {
        return conflict("EVENT_VERSION_CONFLICT", "Event has changed; reload and try again");
    }

    public static EventException stateConflict() {
        return conflict("EVENT_STATE_CONFLICT", "Event operation is not available in this state");
    }

    public static EventException referenceNotShareable() {
        return conflict("EVENT_REFERENCE_NOT_SHAREABLE", "Event references cannot be shared");
    }

    public static EventException privacyHold() {
        return conflict("EVENT_PRIVACY_HOLD", "Event is protected by the privacy workflow");
    }

    public static EventException inUse() {
        return conflict("EVENT_IN_USE", "Event has dependent data and cannot be deleted");
    }

    private static EventException conflict(String code, String message) {
        return new EventException(code, message, HttpStatus.CONFLICT);
    }
}
