package com.company.project.module.user.validator;

import com.company.project.common.exception.ValidationException;
import com.company.project.module.user.dto.request.AdminUserStatusCommand;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import org.springframework.http.MediaType;

/**
 * Pure input validation for platform-admin user endpoints: payload shape,
 * allowlisted fields, bounded lengths and page bounds. Invariants that need
 * locks or transactions stay in the service layer.
 */
public final class AdminUserInput {
    private static final ObjectMapper JSON = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private static final Set<String> STATUS_COMMAND = Set.of("status", "reasonCode");

    private AdminUserInput() {
    }

    public static AdminUserStatusCommand status(String raw) {
        JsonNode value = parse(raw, STATUS_COMMAND);
        if (value.size() != 2) {
            throw invalid();
        }
        String status = text(value, "status", 32, true);
        if (!Set.of("ACTIVE", "INACTIVE", "PENDING", "BANNED").contains(status)) {
            throw invalid();
        }
        return new AdminUserStatusCommand(status, reason(value));
    }

    public static void contentType(String value) {
        try {
            if (value == null || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(value))) {
                throw invalid();
            }
        } catch (IllegalArgumentException ex) {
            throw invalid();
        }
    }

    public static void page(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > 100000) {
            throw invalid();
        }
    }

    public static String searchEmail(String email) {
        if (email == null) {
            return null;
        }
        if (email.isBlank() || email.length() > 255) {
            throw invalid();
        }
        return email;
    }

    private static String reason(JsonNode value) {
        String reason = text(value, "reasonCode", 80, true);
        if (!reason.matches("[A-Z][A-Z0-9_]{1,79}")) {
            throw invalid();
        }
        return reason;
    }

    private static JsonNode parse(String raw, Set<String> allowed) {
        if (raw == null || raw.length() > 2048) {
            throw invalid();
        }
        try (JsonParser parser = JSON.createParser(raw)) {
            JsonNode value = JSON.readTree(parser);
            if (value == null || !value.isObject() || value.isEmpty() || parser.nextToken() != null) {
                throw invalid();
            }
            var fields = value.fieldNames();
            while (fields.hasNext()) {
                if (!allowed.contains(fields.next())) {
                    throw invalid();
                }
            }
            return value;
        } catch (Exception ex) {
            throw invalid();
        }
    }

    private static String text(JsonNode value, String field, int max, boolean required) {
        if (!required) {
            return null;
        }
        JsonNode v = value.path(field);
        if (!v.isTextual() || v.textValue().isBlank() || v.textValue().length() > max) {
            throw invalid();
        }
        return v.textValue();
    }

    private static ValidationException invalid() {
        throw new ValidationException("Invalid admin user request");
    }
}
