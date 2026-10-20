package com.company.project.module.website.support;

import com.company.project.module.website.exception.WebsiteException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import java.io.IOException;
import java.util.Iterator;
import java.util.Set;
import java.util.regex.Pattern;

public final class WebsiteInput {
    private static final Pattern SLUG = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
    private static final Set<String> RESERVED = Set.of("admin", "api", "access", "content", "me", "posts");
    private static final ObjectMapper JSON = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

    private WebsiteInput() {
    }

    public static JsonNode parse(String raw, Set<String> allowed) {
        return parse(raw, allowed, 16384);
    }

    public static JsonNode parse(String raw, Set<String> allowed, int maxLength) {
        if (raw == null || raw.length() > maxLength) {
            throw WebsiteException.invalid();
        }
        try (JsonParser parser = JSON.createParser(raw)) {
            JsonNode body = JSON.readTree(parser);
            if (body == null || !body.isObject() || body.isEmpty() || parser.nextToken() != null) {
                throw WebsiteException.invalid();
            }
            Iterator<String> fields = body.fieldNames();
            while (fields.hasNext()) {
                if (!allowed.contains(fields.next())) {
                    throw WebsiteException.invalid();
                }
            }
            return body;
        } catch (IOException | IllegalArgumentException ex) {
            throw WebsiteException.invalid();
        }
    }

    public static String text(JsonNode body, String name, int max) {
        JsonNode value = body.get(name);
        if (value == null || !value.isTextual()) {
            throw WebsiteException.invalid();
        }
        return text(value.textValue(), max);
    }

    public static String text(String value, int max) {
        if (value == null || value.trim().isEmpty() || value.trim().length() > max) {
            throw WebsiteException.invalid();
        }
        return value.trim();
    }

    public static String slug(String value) {
        return slug(value, 63);
    }

    public static String slug(String value, int maxLength) {
        if (value == null || value.length() < 3 || value.length() > maxLength || !SLUG.matcher(value).matches()
                || RESERVED.contains(value)) {
            throw WebsiteException.invalid();
        }
        return value;
    }

    public static long version(JsonNode body) {
        JsonNode value = body.get("version");
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 0) {
            throw WebsiteException.invalid();
        }
        return value.longValue();
    }

    public static void defaults(JsonNode body) {
        if (body.has("theme") && (!body.path("theme").isTextual() || !"DEFAULT".equals(body.path("theme").textValue()))
                || body.has("visibility") && (!body.path("visibility").isTextual() || !"PRIVATE".equals(body.path("visibility").textValue()))) {
            throw WebsiteException.invalid();
        }
    }

    public static void jsonContentType(String type) {
        try {
            if (type == null || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(type))) {
                throw WebsiteException.media();
            }
        } catch (IllegalArgumentException ex) {
            throw WebsiteException.media();
        }
    }
}
