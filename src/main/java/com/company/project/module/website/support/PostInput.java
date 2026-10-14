package com.company.project.module.website.support;

import com.company.project.module.website.enums.PostStatus;
import com.company.project.module.website.exception.WebsiteException;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.util.MultiValueMap;
import java.util.Set;

public final class PostInput {
    public static final int MAX_JSON_LENGTH = 310000;

    private PostInput() {
    }

    public static String excerpt(String value) {
        if (value != null && value.trim().length() > 255) {
            throw WebsiteException.invalid();
        }
        return value == null ? null : value.trim();
    }

    public static String excerpt(JsonNode body) {
        JsonNode value = body.get("excerpt");
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            throw WebsiteException.invalid();
        }
        return excerpt(value.textValue());
    }

    public static void noBody(String body) {
        if (body != null) {
            throw WebsiteException.invalid();
        }
    }

    public static void query(MultiValueMap<String, String> query, Set<String> allowed) {
        if (query.entrySet().stream().anyMatch(e -> !allowed.contains(e.getKey()) || e.getValue().size() != 1)) {
            throw WebsiteException.invalid();
        }
    }

    public static long number(String value) {
        if (value == null || !value.matches("[0-9]+")) {
            throw WebsiteException.invalid();
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw WebsiteException.invalid();
        }
    }

    public static int page(MultiValueMap<String, String> query, String key, int fallback) {
        long value = query.containsKey(key) ? number(query.getFirst(key)) : fallback;
        if (value > Integer.MAX_VALUE || "size".equals(key) && (value < 1 || value > 100)) {
            throw WebsiteException.invalid();
        }
        return (int) value;
    }

    public static PostStatus status(String value) {
        if (value == null) {
            return null;
        }
        try {
            PostStatus status = PostStatus.valueOf(value);
            if (status == PostStatus.DELETED) {
                throw WebsiteException.invalid();
            }
            return status;
        } catch (IllegalArgumentException ex) {
            throw WebsiteException.invalid();
        }
    }
}
