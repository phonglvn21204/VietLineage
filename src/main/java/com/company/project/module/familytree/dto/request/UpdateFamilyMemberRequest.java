package com.company.project.module.familytree.dto.request;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Set;

/**
 * Keep omission distinct from explicit null. Validation happens after merging the current profile.
 */
public record UpdateFamilyMemberRequest(JsonNode fields, long expectedVersion) {
    private static final Set<String> ALLOWED =
            Set.of(
                    "expectedVersion",
                    "fullName",
                    "gender",
                    "birthDate",
                    "deathDate",
                    "deathAnniversary",
                    "dateOfBirth",
                    "dateOfDeath",
                    "lifeStatus",
                    "unknownName",
                    "visibility",
                    "names",
                    "biography",
                    "hometown",
                    "avatarUrl",
                    "generationLevel");

    public static UpdateFamilyMemberRequest fromJson(JsonNode body) {
        if (body == null || !body.isObject() || body.size() < 2) {
            throw new BadRequestException("Provide a profile change and expectedVersion");
        }
        body.fieldNames()
                .forEachRemaining(
                        f -> {
                            if (!ALLOWED.contains(f)) {
                                throw new BadRequestException("Unsupported member field");
                            }
                        });
        JsonNode version = body.get("expectedVersion");
        if (version == null
                || !version.isIntegralNumber()
                || !version.canConvertToLong()
                || version.longValue() < 0) {
            throw new BadRequestException("expectedVersion is required");
        }
        return new UpdateFamilyMemberRequest(body.deepCopy(), version.longValue());
    }
}
