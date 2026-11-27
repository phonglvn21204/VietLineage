package com.company.project.module.profileshare.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.profileshare.dto.request.ProfileShareRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashSet;
import java.util.Set;

public final class ProfileShareInput {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    public static final Set<String> MEMBER_FIELDS = Set.of("fullName", "avatarUrl", "gender",
            "birthDate", "deathDate", "hometown", "biography");
    public static final Set<String> USER_FIELDS = Set.of("fullName", "avatarUrl");
    private static final Set<String> KEYS = Set.of("fields", "expiresAt", "expectedVersion",
            "expectedMemberVersion", "consentConfirmed");

    private ProfileShareInput() {}

    public static JsonNode body(String raw) {
        if (raw == null || raw.length() > 4096) {
            throw invalid();
        }
        try {
            return JSON.readTree(raw);
        } catch (Exception ex) {
            throw invalid();
        }
    }

    public static ProfileShareRequest parse(JsonNode body, boolean member) {
        if (body == null || !body.isObject()) {
            throw invalid();
        }
        body.fieldNames().forEachRemaining(key -> {
            if (!KEYS.contains(key)) {
                throw invalid();
            }
        });
        JsonNode fields = body.path("fields");
        Set<String> allowed = member ? MEMBER_FIELDS : USER_FIELDS;
        if (!fields.isArray() || fields.isEmpty() || fields.size() > allowed.size()) {
            throw invalid();
        }
        Set<String> selected = new LinkedHashSet<>();
        for (JsonNode field : fields) {
            if (!field.isTextual() || !allowed.contains(field.textValue()) || !selected.add(field.textValue())) {
                throw invalid();
            }
        }
        Instant expiry = null;
        JsonNode value = body.path("expiresAt");
        if (!value.isMissingNode() && !value.isNull()) {
            if (!value.isTextual() || value.textValue().length() > 40) {
                throw invalid();
            }
            try {
                expiry = Instant.parse(value.textValue());
            } catch (DateTimeParseException ex) {
                throw invalid();
            }
            if (!expiry.isAfter(Instant.now()) || expiry.isAfter(Instant.now().plusSeconds(366L * 86400))) {
                throw invalid();
            }
        }
        if (body.has("consentConfirmed") && !body.path("consentConfirmed").isBoolean()) {
            throw invalid();
        }
        Long memberVersion = version(body, "expectedMemberVersion");
        if (member && memberVersion == null) {
            throw invalid();
        }
        return new ProfileShareRequest(Set.copyOf(selected), expiry, version(body, "expectedVersion"),
                memberVersion, body.path("consentConfirmed").asBoolean(false));
    }

    public static Long revokeVersion(JsonNode body) {
        if (body == null || !body.isObject() || body.size() != 1 || !body.has("expectedVersion")) {
            throw invalid();
        }
        return version(body, "expectedVersion");
    }

    public static boolean token(String value) {
        return value != null && value.matches("[A-Za-z0-9_-]{43}");
    }

    private static Long version(JsonNode body, String key) {
        JsonNode value = body.path(key);
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 0) {
            throw invalid();
        }
        return value.longValue();
    }

    private static BadRequestException invalid() {
        return new BadRequestException("Invalid profile sharing settings");
    }
}
