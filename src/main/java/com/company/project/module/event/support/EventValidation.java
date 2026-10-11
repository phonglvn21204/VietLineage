package com.company.project.module.event.support;

import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.exception.EventException;

import java.time.LocalDateTime;

public final class EventValidation {
    public static final String TIME_ZONE = "Asia/Ho_Chi_Minh";

    private EventValidation() {
    }

    public static String name(String value) {
        if (value == null || value.codePoints().anyMatch(Character::isISOControl)) {
            throw EventException.invalidRequest();
        }
        String normalized = value.strip();
        if (normalized.isEmpty()
                || normalized.length() > 255
                || normalized.codePoints().allMatch(EventValidation::isSpace)) {
            throw EventException.invalidRequest();
        }
        return normalized;
    }

    public static String description(String value) {
        if (value == null) {
            return null;
        }
        if (value.length() > 5000
                || value.codePoints().anyMatch(c -> Character.isISOControl(c)
                        && c != '\n' && c != '\r' && c != '\t')) {
            throw EventException.invalidRequest();
        }
        String normalized = value.strip();
        return normalized.codePoints().allMatch(EventValidation::isSpace) ? null : normalized;
    }

    public static EventType type(EventType value) {
        if (value == null) {
            throw EventException.invalidRequest();
        }
        return value;
    }

    public static Long referenceId(Long value) {
        if (value != null && value <= 0) {
            throw EventException.invalidRequest();
        }
        return value;
    }

    public static void version(long value) {
        if (value < 0) {
            throw EventException.invalidRequest();
        }
    }

    public static void times(LocalDateTime start, LocalDateTime end) {
        date(start);
        date(end);
        if (end != null && (start == null || !end.isAfter(start))) {
            throw EventException.invalidRequest();
        }
    }

    public static void date(LocalDateTime value) {
        if (value != null
                && (value.getNano() != 0 || value.getYear() < 1 || value.getYear() > 9999)) {
            throw EventException.invalidRequest();
        }
    }

    private static boolean isSpace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }
}
