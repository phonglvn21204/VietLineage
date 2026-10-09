package com.company.project.module.location.dto.request;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Iterator;
import java.util.Set;

/**
 * Explicit create allowlist (Task 11 style). The app's Spring-managed
 * ObjectMapper silently ignores unknown JSON properties, so bean binding
 * cannot enforce the allowlist — parsing JsonNode keeps
 * {@code clanId}/{@code id}/credential smuggling a 400 instead of a 403.
 */
public record CreateLocationRequest(
        String name,
        String locationType,
        String visibility,
        String address,
        String commune,
        String district,
        String province,
        Double latitude,
        Double longitude,
        String description) {

    private static final Set<String> ALLOWED_FIELDS = Set.of(
            "name", "locationType", "visibility", "address", "commune",
            "district", "province", "latitude", "longitude", "description");

    private static final Set<String> TEXT_FIELDS = Set.of(
            "name", "locationType", "visibility", "address", "commune",
            "district", "province", "description");
    private static final Set<String> NUMBER_FIELDS = Set.of("latitude", "longitude");

    public static CreateLocationRequest fromJson(JsonNode body) {
        if (body == null || !body.isObject() || body.size() == 0) {
            throw new BadRequestException("Provide location fields to create");
        }
        Iterator<String> names = body.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!ALLOWED_FIELDS.contains(name)) {
                throw new BadRequestException("Location field cannot be set: " + name);
            }
        }
        for (String field : TEXT_FIELDS) {
            JsonNode node = body.get(field);
            if (node != null && !node.isNull() && !node.isTextual()) {
                throw new BadRequestException(field + " must be a string or null");
            }
        }
        for (String field : NUMBER_FIELDS) {
            JsonNode node = body.get(field);
            if (node != null && !node.isNull() && !node.isNumber()) {
                throw new BadRequestException(field + " must be a number or null");
            }
        }
        return new CreateLocationRequest(
                textOrNull(body, "name"),
                textOrNull(body, "locationType"),
                textOrNull(body, "visibility"),
                textOrNull(body, "address"),
                textOrNull(body, "commune"),
                textOrNull(body, "district"),
                textOrNull(body, "province"),
                numberOrNull(body, "latitude"),
                numberOrNull(body, "longitude"),
                textOrNull(body, "description"));
    }

    private static String textOrNull(JsonNode body, String field) {
        JsonNode node = body.get(field);
        return (node == null || node.isNull()) ? null : node.textValue();
    }

    private static Double numberOrNull(JsonNode body, String field) {
        JsonNode node = body.get(field);
        return (node == null || node.isNull()) ? null : node.doubleValue();
    }
}

