package com.company.project.module.donation.support;

import com.company.project.module.donation.exception.DonationException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class DonationJsonInput {
    private final ObjectMapper mapper;

    public JsonNode read(String raw, Set<String> allowed) {
        if (raw == null || raw.length() > 16384) {
            throw DonationException.invalidRequest();
        }
        try {
            JsonNode body = mapper.readerFor(JsonNode.class)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(raw);
            if (body == null || !body.isObject()) {
                throw DonationException.invalidRequest();
            }
            body.fieldNames().forEachRemaining(key -> {
                if (!allowed.contains(key)) {
                    throw DonationException.invalidRequest();
                }
            });
            return body;
        } catch (DonationException ex) {
            throw ex;
        } catch (IOException ex) {
            throw DonationException.invalidRequest();
        }
    }

    public static String text(JsonNode body, String key, int limit, boolean required) {
        JsonNode value = body.get(key);
        if (value == null || value.isNull()) {
            if (required) {
                throw DonationException.invalidRequest();
            }
            return null;
        }
        if (!value.isTextual()) {
            throw DonationException.invalidRequest();
        }
        String result = value.textValue().strip();
        if (result.isBlank() || result.length() > limit
                || result.codePoints().anyMatch(Character::isISOControl)) {
            throw DonationException.invalidRequest();
        }
        return result;
    }

    public static long version(JsonNode body, String key) {
        JsonNode value = body.get(key);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 0) {
            throw DonationException.invalidRequest();
        }
        return value.longValue();
    }

    public static Long id(JsonNode body, String key) {
        if (!body.hasNonNull(key)) {
            return null;
        }
        long value = version(body, key);
        if (value == 0) {
            throw DonationException.invalidRequest();
        }
        return value;
    }

    public static LocalDateTime date(JsonNode body, String key) {
        String value = text(body, key, 19, false);
        if (value == null) {
            return null;
        }
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}")) {
            throw DonationException.invalidRequest();
        }
        try {
            LocalDateTime result = LocalDateTime.parse(value);
            if (result.getYear() == 0) {
                throw DonationException.invalidRequest();
            }
            return result;
        } catch (DateTimeParseException ex) {
            throw DonationException.invalidRequest();
        }
    }
}
