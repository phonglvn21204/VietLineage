package com.company.project.module.user.dto.request;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Iterator;
import java.util.Set;

/**
 * Explicit PATCH allowlist. Distinguishes an omitted property from JSON null:
 * - omitted: keep existing value
 * - avatarUrl: null or blank: clear existing avatar
 * - fullName: null: invalid (do not erase the account's name)
 * <p>
 * Reject unknown fields rather than silently accepting attempts to change
 * phone/email/status/password/Google subject through a generic profile API.
 */
public record UpdateMyProfileRequest(
        boolean fullNameProvided,
        String fullName,
        boolean avatarUrlProvided,
        String avatarUrl) {

    private static final Set<String> ALLOWED_FIELDS = Set.of("fullName", "avatarUrl");

    public static UpdateMyProfileRequest fromJson(JsonNode body) {
        if (body == null || !body.isObject() || body.size() == 0) {
            throw new BadRequestException("Provide fullName and/or avatarUrl");
        }

        Iterator<String> names = body.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!ALLOWED_FIELDS.contains(name)) {
                throw new BadRequestException("Profile field cannot be updated: " + name);
            }
        }

        boolean nameProvided = body.has("fullName");
        boolean avatarProvided = body.has("avatarUrl");
        if (nameProvided && !body.get("fullName").isTextual()) {
            throw new BadRequestException("fullName must be a string");
        }
        JsonNode avatar = body.get("avatarUrl");
        if (avatarProvided && !avatar.isNull() && !avatar.isTextual()) {
            throw new BadRequestException("avatarUrl must be a string or null");
        }

        return new UpdateMyProfileRequest(
                nameProvided,
                nameProvided ? body.get("fullName").textValue() : null,
                avatarProvided,
                avatarProvided && !avatar.isNull() ? avatar.textValue() : null);
    }
}

