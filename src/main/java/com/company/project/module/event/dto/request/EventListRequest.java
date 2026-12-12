package com.company.project.module.event.dto.request;

import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.support.EventJsonInput;
import com.company.project.module.event.support.EventValidation;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.util.MultiValueMap;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

public record EventListRequest(
        int page, int size, EventType type, EventStatus status,
        LocalDateTime from, LocalDateTime to, Long branchId) {
    public EventListRequest(int page, int size, EventType type, EventStatus status, LocalDateTime from, LocalDateTime to) {
        this(page, size, type, status, from, to, null);
    }
    private static final Set<String> ALLOWED = Set.of("page", "size", "type", "status", "from", "to", "branchId");

    public EventListRequest {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw EventException.invalidRequest();
        }
        EventValidation.referenceId(branchId);
        EventValidation.date(from);
        EventValidation.date(to);
        if ((from == null) != (to == null) || from != null && !from.isBefore(to)) {
            throw EventException.invalidRequest();
        }
    }

    public static EventListRequest fromQuery(MultiValueMap<String, String> query) {
        requireParameters(query, ALLOWED);
        return new EventListRequest(
                integer(query, "page", 0), integer(query, "size", 20),
                enumeration(query, "type", EventType.class),
                enumeration(query, "status", EventStatus.class),
                date(query, "from"), date(query, "to"), reference(query, "branchId"));
    }

    private static Long reference(MultiValueMap<String, String> query, String key) {
        String value = query.getFirst(key);
        if (value == null) {
            return null;
        }
        try {
            if (!value.matches("[0-9]+")) {
                throw EventException.invalidRequest();
            }
            return EventValidation.referenceId(Long.parseLong(value));
        } catch (NumberFormatException ex) {
            throw EventException.invalidRequest();
        }
    }

    public static void requireParameters(MultiValueMap<String, String> query, Set<String> allowed) {
        if (query == null) {
            throw EventException.invalidRequest();
        }
        query.forEach((key, values) -> {
            if (!allowed.contains(key) || values == null || values.size() != 1
                    || values.get(0) == null || values.get(0).isBlank()) {
                throw EventException.invalidRequest();
            }
        });
    }

    public static long deleteVersion(MultiValueMap<String, String> query) {
        requireParameters(query, Set.of("expectedVersion"));
        String value = query.getFirst("expectedVersion");
        if (value == null || !value.matches("[0-9]+")) {
            throw EventException.invalidRequest();
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw EventException.invalidRequest();
        }
    }

    private static int integer(MultiValueMap<String, String> query, String key, int fallback) {
        String value = query.getFirst(key);
        if (value == null) {
            return fallback;
        }
        if (!value.matches("[0-9]+")) {
            throw EventException.invalidRequest();
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            throw EventException.invalidRequest();
        }
    }

    private static <T extends Enum<T>> T enumeration(
            MultiValueMap<String, String> query, String key, Class<T> type) {
        String value = query.getFirst(key);
        if (value == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException ex) {
            throw EventException.invalidRequest();
        }
    }

    private static LocalDateTime date(MultiValueMap<String, String> query, String key) {
        List<String> values = query.get(key);
        if (values == null) {
            return null;
        }
        ObjectNode body = JsonNodeFactory.instance.objectNode().put(key, values.get(0));
        return EventJsonInput.date(body, key);
    }
}
