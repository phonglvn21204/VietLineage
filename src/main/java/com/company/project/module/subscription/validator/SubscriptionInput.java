package com.company.project.module.subscription.validator;

import com.company.project.module.subscription.dto.request.CancelSubscriptionOrderRequest;
import com.company.project.module.subscription.dto.request.CreateSubscriptionOrderRequest;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.Iterator;
import java.util.Set;
import org.springframework.http.MediaType;

public final class SubscriptionInput {
    private static final ObjectMapper JSON = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

    private SubscriptionInput() {
    }

    public static CreateSubscriptionOrderRequest order(String raw) {
        JsonNode value = parse(raw, Set.of("planCode", "planVersion"));
        if (value.size() != 2 || !value.path("planCode").isTextual()) {
            throw SubscriptionException.invalid();
        }
        return new CreateSubscriptionOrderRequest(value.path("planCode").textValue(), version(value));
    }

    public static CancelSubscriptionOrderRequest cancel(String raw) {
        JsonNode value = parse(raw, Set.of("version"));
        if (value.size() != 1) {
            throw SubscriptionException.invalid();
        }
        return new CancelSubscriptionOrderRequest(version(value));
    }

    public static long cancelSubscription(String raw) {
        JsonNode value = parse(raw, Set.of("periodId"));
        JsonNode field = value.path("periodId");
        if (value.size() != 1 || !field.isIntegralNumber() || !field.canConvertToLong() || field.longValue() <= 0) {
            throw SubscriptionException.invalid();
        }
        return field.longValue();
    }

    public static void contentType(String value) {
        try {
            if (value == null || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(value))) {
                throw SubscriptionException.invalid();
            }
        } catch (IllegalArgumentException ex) {
            throw SubscriptionException.invalid();
        }
    }

    private static JsonNode parse(String raw, Set<String> allowed) {
        if (raw == null || raw.length() > 2048) {
            throw SubscriptionException.invalid();
        }
        try (JsonParser parser = JSON.createParser(raw)) {
            JsonNode value = JSON.readTree(parser);
            if (value == null || !value.isObject() || value.isEmpty() || parser.nextToken() != null) {
                throw SubscriptionException.invalid();
            }
            Iterator<String> fields = value.fieldNames();
            while (fields.hasNext()) {
                if (!allowed.contains(fields.next())) {
                    throw SubscriptionException.invalid();
                }
            }
            return value;
        } catch (IOException | IllegalArgumentException ex) {
            throw SubscriptionException.invalid();
        }
    }

    private static long version(JsonNode value) {
        JsonNode field = value.has("version") ? value.get("version") : value.get("planVersion");
        if (field == null || !field.isIntegralNumber() || !field.canConvertToLong() || field.longValue() < 0) {
            throw SubscriptionException.invalid();
        }
        return field.longValue();
    }
}
