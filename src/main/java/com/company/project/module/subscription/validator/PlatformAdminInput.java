package com.company.project.module.subscription.validator;

import com.company.project.module.subscription.dto.request.AdminPlanCommand;
import com.company.project.module.subscription.dto.request.AdminPlanTerms;
import com.company.project.module.subscription.dto.request.AdminSettingsCommand;
import com.company.project.module.subscription.dto.request.AdminSettingsTerms;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Set;

public final class PlatformAdminInput {
    private static final ObjectMapper JSON = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private static final Set<String> PLAN = Set.of("code", "version", "name", "description", "price", "currency",
            "durationDays", "maxTrees", "maxMembers", "maxRetroRestorations", "saleEnabled",
            "reasonCode", "note", "sourceRevisionId");
    private static final Set<String> SETTINGS = Set.of("version", "freeMaxTrees", "freeMaxMembers",
            "newOrdersEnabled", "renewalsEnabled", "checkoutTtlMinutes", "retroRequestsEnabled",
            "acknowledgeReduction", "reasonCode", "note", "sourceRevisionId");

    private PlatformAdminInput() {
    }

    public static AdminPlanCommand plan(String raw, boolean create) {
        JsonNode n = parse(raw, PLAN);
        String code = create ? text(n, "code", 100, true) : null;
        if (create && (!code.matches("[A-Z][A-Z0-9_]{1,99}") || "FREE".equals(code))
                || !create && n.has("code") || create && (n.has("version") || n.has("sourceRevisionId"))) {
            throw SubscriptionException.invalid();
        }
        JsonNode price = n.path("price");
        if (!price.isNumber() || price.decimalValue().compareTo(BigDecimal.ZERO) <= 0
                || price.decimalValue().compareTo(new BigDecimal("9999999999")) > 0
                || price.decimalValue().stripTrailingZeros().scale() > 0
                || !"VND".equals(text(n, "currency", 3, true))) {
            throw SubscriptionException.invalid();
        }
        boolean sale = n.has("saleEnabled") ? bool(n, "saleEnabled") : false;
        if (!create && !n.has("saleEnabled") || sale && price.decimalValue().compareTo(new BigDecimal("5000")) < 0) {
            throw SubscriptionException.invalid();
        }
        return new AdminPlanCommand(code, create ? null : number(n, "version", 0, Long.MAX_VALUE),
                new AdminPlanTerms(text(n, "name", 255, true), text(n, "description", 4000, false),
                        price.decimalValue(), "VND", (int) number(n, "durationDays", 1, 3650),
                        quota(n, "maxTrees"), quota(n, "maxMembers"), quota(n, "maxRetroRestorations"), sale),
                reason(n), text(n, "note", 500, false), optionalId(n, "sourceRevisionId"));
    }

    public static AdminSettingsCommand settings(String raw) {
        JsonNode n = parse(raw, SETTINGS);
        return new AdminSettingsCommand(number(n, "version", 0, Long.MAX_VALUE),
                new AdminSettingsTerms(quota(n, "freeMaxTrees"), quota(n, "freeMaxMembers"),
                        bool(n, "newOrdersEnabled"), bool(n, "renewalsEnabled"),
                        (int) number(n, "checkoutTtlMinutes", 5, 15), bool(n, "retroRequestsEnabled")),
                n.has("acknowledgeReduction") && bool(n, "acknowledgeReduction"),
                reason(n), text(n, "note", 500, false), optionalId(n, "sourceRevisionId"));
    }

    public static void page(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > 100000) {
            throw SubscriptionException.invalid();
        }
    }

    /** Parses a bounded ISO-8601 timestamp query parameter used by admin lookups. */
    public static java.time.LocalDateTime time(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            java.time.LocalDateTime value = java.time.LocalDateTime.parse(raw);
            if (value.getYear() < 2000 || value.getYear() > 2999) {
                throw SubscriptionException.invalid();
            }
            return value;
        } catch (java.time.format.DateTimeParseException ex) {
            throw SubscriptionException.invalid();
        }
    }

    private static JsonNode parse(String raw, Set<String> allowed) {
        if (raw == null || raw.getBytes(StandardCharsets.UTF_8).length > 16384) {
            throw SubscriptionException.invalid();
        }
        try (JsonParser parser = JSON.createParser(raw)) {
            JsonNode n = JSON.readTree(parser);
            if (n == null || !n.isObject() || n.isEmpty() || parser.nextToken() != null) {
                throw SubscriptionException.invalid();
            }
            var fields = n.fieldNames();
            while (fields.hasNext()) {
                if (!allowed.contains(fields.next())) {
                    throw SubscriptionException.invalid();
                }
            }
            return n;
        } catch (IOException | IllegalArgumentException ex) {
            throw SubscriptionException.invalid();
        }
    }

    private static String text(JsonNode n, String field, int max, boolean required) {
        JsonNode v = n.get(field);
        if (!required && (v == null || v.isNull())) {
            return null;
        }
        if (v == null || !v.isTextual() || v.textValue().length() > max
                || required && v.textValue().isBlank()) {
            throw SubscriptionException.invalid();
        }
        return v.textValue();
    }

    private static long number(JsonNode n, String field, long min, long max) {
        JsonNode v = n.path(field);
        if (!v.isIntegralNumber() || !v.canConvertToLong() || v.longValue() < min || v.longValue() > max) {
            throw SubscriptionException.invalid();
        }
        return v.longValue();
    }

    private static int quota(JsonNode n, String field) {
        return (int) number(n, field, 0, 1000000);
    }

    private static boolean bool(JsonNode n, String field) {
        if (!n.path(field).isBoolean()) {
            throw SubscriptionException.invalid();
        }
        return n.get(field).booleanValue();
    }

    private static Long optionalId(JsonNode n, String field) {
        return !n.has(field) || n.get(field).isNull() ? null : number(n, field, 1, Long.MAX_VALUE);
    }

    private static String reason(JsonNode n) {
        String reason = text(n, "reasonCode", 80, true);
        if (!reason.matches("[A-Z][A-Z0-9_]{1,79}")) {
            throw SubscriptionException.invalid();
        }
        return reason;
    }
}
