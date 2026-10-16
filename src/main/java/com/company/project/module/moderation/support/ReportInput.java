package com.company.project.module.moderation.support;

import com.company.project.module.moderation.enums.ReportStatus;
import com.company.project.module.moderation.exception.ReportException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.util.MultiValueMap;

import java.io.IOException;
import java.util.Set;

public final class ReportInput {
    private static final ObjectMapper JSON = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

    private ReportInput() {
    }

    public static JsonNode parse(String raw, Set<String> fields) {
        if (raw == null || raw.length() > 8192) {
            throw ReportException.invalid();
        }
        try (JsonParser parser = JSON.createParser(raw)) {
            JsonNode node = JSON.readTree(parser);
            if (parser.nextToken() != null) {
                throw ReportException.invalid();
            }
            object(node, fields);
            return node;
        } catch (IOException | IllegalArgumentException error) {
            throw ReportException.invalid();
        }
    }

    public static void object(JsonNode node, Set<String> fields) {
        if (node == null || !node.isObject() || node.isEmpty()) {
            throw ReportException.invalid();
        }
        node.fieldNames().forEachRemaining(name -> {
            if (!fields.contains(name)) {
                throw ReportException.invalid();
            }
        });
    }

    public static String text(JsonNode node, String field, int min, int max) {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual()) {
            throw ReportException.invalid();
        }
        String text = value.textValue().replaceAll("^[\\s\\p{Z}]+|[\\s\\p{Z}]+$", "");
        int length = text.codePointCount(0, text.length());
        if (length < min || length > max || text.indexOf('\0') >= 0) {
            throw ReportException.invalid();
        }
        for (int i = 0; i < text.length(); i++) {
            char valueChar = text.charAt(i);
            if (Character.isHighSurrogate(valueChar)) {
                if (i + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(++i))) {
                    throw ReportException.invalid();
                }
            } else if (Character.isLowSurrogate(valueChar)) {
                throw ReportException.invalid();
            }
        }
        return text;
    }

    public static long number(JsonNode node, String name, long min) {
        JsonNode value = node.get(name);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < min) {
            throw ReportException.invalid();
        }
        return value.longValue();
    }

    public static long id(Long id) {
        if (id == null || id <= 0) {
            throw ReportException.invalid();
        }
        return id;
    }

    public static void json(String contentType) {
        try {
            if (contentType == null || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(contentType))) {
                throw ReportException.media();
            }
        } catch (IllegalArgumentException error) {
            throw ReportException.media();
        }
    }

    public static void query(MultiValueMap<String, String> values, Set<String> fields, String body) {
        if (body != null || values.entrySet().stream().anyMatch(e -> !fields.contains(e.getKey()) || e.getValue().size() != 1)) {
            throw ReportException.invalid();
        }
    }

    public static int page(MultiValueMap<String, String> query, String field, int fallback) {
        String raw = query.getFirst(field);
        if (raw == null && !query.containsKey(field)) {
            return fallback;
        }
        try {
            if (raw == null || !raw.matches("[0-9]+")) {
                throw ReportException.invalid();
            }
            return Integer.parseInt(raw);
        } catch (NumberFormatException error) {
            throw ReportException.invalid();
        }
    }

    public static ReportStatus status(MultiValueMap<String, String> query) {
        if (!query.containsKey("status")) {
            return null;
        }
        try {
            return ReportStatus.valueOf(query.getFirst("status"));
        } catch (IllegalArgumentException | NullPointerException error) {
            throw ReportException.invalid();
        }
    }
}
