package com.company.project.module.location.dto.request;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Iterator;
import java.util.Set;

/**
 * Explicit PATCH allowlist (Task 11 style). Omitted property keeps the stored
 * value; explicit JSON null clears nullable text/coordinates but is rejected
 * for NOT NULL columns (name, enums) and for splits of the lat/lng pair
 * (checked in the service on merged values).
 */
public record UpdateLocationRequest(
        boolean nameProvided, String name,
        boolean locationTypeProvided, String locationType,
        boolean visibilityProvided, String visibility,
        boolean addressProvided, String address,
        boolean communeProvided, String commune,
        boolean districtProvided, String district,
        boolean provinceProvided, String province,
        boolean descriptionProvided, String description,
        boolean latitudeProvided, Double latitude,
        boolean longitudeProvided, Double longitude) {

    private static final Set<String> ALLOWED_FIELDS = Set.of(
            "name", "locationType", "visibility", "address", "commune",
            "district", "province", "description", "latitude", "longitude");

    private static final Set<String> TEXT_FIELDS = Set.of(
            "name", "locationType", "visibility", "address", "commune",
            "district", "province", "description");
    private static final Set<String> NUMBER_FIELDS = Set.of("latitude", "longitude");

    public static UpdateLocationRequest fromJson(JsonNode body) {
        if (body == null || !body.isObject() || body.size() == 0) {
            throw new BadRequestException("Provide at least one field to update");
        }
        Iterator<String> names = body.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!ALLOWED_FIELDS.contains(name)) {
                throw new BadRequestException("Location field cannot be updated: " + name);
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
        return new UpdateLocationRequest(
                body.has("name"), textOrNull(body, "name"),
                body.has("locationType"), textOrNull(body, "locationType"),
                body.has("visibility"), textOrNull(body, "visibility"),
                body.has("address"), textOrNull(body, "address"),
                body.has("commune"), textOrNull(body, "commune"),
                body.has("district"), textOrNull(body, "district"),
                body.has("province"), textOrNull(body, "province"),
                body.has("description"), textOrNull(body, "description"),
                body.has("latitude"), numberOrNull(body, "latitude"),
                body.has("longitude"), numberOrNull(body, "longitude"));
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

