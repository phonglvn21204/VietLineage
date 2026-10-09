package com.company.project.module.auth.dto.request;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;

import java.io.IOException;
import java.util.Locale;

/**
 * Normalizes email during JSON parsing so Bean Validation sees the trimmed,
 * lowercased value (property editors don't run for {@code @RequestBody}).
 */
public class TrimmedEmailDeserializer extends StdDeserializer<String> {

    protected TrimmedEmailDeserializer() {
        super(String.class);
    }

    @Override
    public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        String value = parser.getValueAsString();
        if (value == null) {
            return null;
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }
}

