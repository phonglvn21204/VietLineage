package com.company.project.module.notification.support;

import com.company.project.module.notification.exception.NotificationException;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Set;

public final class NotificationInput {
    private NotificationInput() {
    }

    public static void object(JsonNode body, Set<String> allowed, int size) {
        if (body == null || !body.isObject() || body.size() != size) {
            throw NotificationException.invalidRequest();
        }
        body.fieldNames().forEachRemaining(name -> {
            if (!allowed.contains(name)) {
                throw NotificationException.invalidRequest();
            }
        });
    }

    public static long number(JsonNode body, String name) {
        JsonNode node = body.get(name);
        if (node == null || !node.isIntegralNumber() || !node.canConvertToLong() || node.longValue() < 0) {
            throw NotificationException.invalidRequest();
        }
        return node.longValue();
    }

    public static boolean enabled(JsonNode body) {
        JsonNode value = body.get("enabled");
        if (value == null || !value.isBoolean()) {
            throw NotificationException.invalidRequest();
        }
        return value.booleanValue();
    }

    public static void inApp(JsonNode body) {
        JsonNode value = body.get("channel");
        if (value == null || !value.isTextual()) {
            throw NotificationException.invalidRequest();
        }
        if (!value.textValue().equals("IN_APP")) {
            throw NotificationException.unsupportedChannel();
        }
    }

    public static String name(JsonNode body) {
        JsonNode node = body.get("name");
        if (node == null || !node.isTextual()) {
            throw NotificationException.invalidRequest();
        }
        String value = node.textValue().strip();
        if (value.isBlank() || value.length() > 255 || value.codePoints().anyMatch(Character::isISOControl)) {
            throw NotificationException.invalidRequest();
        }
        return value;
    }
}
