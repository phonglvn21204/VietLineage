package com.company.project.module.event.support;

import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.exception.EventException;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class EventJsonInput {
    private static final Pattern DATE_PATTERN = Pattern.compile(
            "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter
            .ofPattern("uuuu-MM-dd'T'HH:mm:ss", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    private EventJsonInput() {
    }

    public static void object(JsonNode body, Set<String> allowed, int minimumSize) {
        if (body == null || !body.isObject() || body.size() < minimumSize) {
            throw EventException.invalidRequest();
        }
        Iterator<String> names = body.fieldNames();
        while (names.hasNext()) {
            if (!allowed.contains(names.next())) {
                throw EventException.invalidRequest();
            }
        }
    }

    public static String text(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            throw EventException.invalidRequest();
        }
        return value.textValue();
    }

    public static EventType type(JsonNode body, EventType defaultValue) {
        if (!body.has("type")) {
            return defaultValue;
        }
        String value = text(body, "type");
        if (value == null) {
            throw EventException.invalidRequest();
        }
        try {
            return EventType.valueOf(value);
        } catch (IllegalArgumentException ex) {
            throw EventException.invalidRequest();
        }
    }

    public static Long referenceId(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() <= 0) {
            throw EventException.invalidRequest();
        }
        return value.longValue();
    }

    public static long version(JsonNode body) {
        JsonNode value = body.get("expectedVersion");
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong()
                || value.longValue() < 0) {
            throw EventException.invalidRequest();
        }
        return value.longValue();
    }

    public static LocalDateTime date(JsonNode body, String field) {
        String value = text(body, field);
        if (value == null) {
            return null;
        }
        if (!DATE_PATTERN.matcher(value).matches()) {
            throw EventException.invalidRequest();
        }
        try {
            LocalDateTime parsed = LocalDateTime.parse(value, DATE_FORMAT);
            EventValidation.date(parsed);
            return parsed;
        } catch (DateTimeException ex) {
            throw EventException.invalidRequest();
        }
    }
}
