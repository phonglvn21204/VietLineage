package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;

import java.util.Set;

/** Validates merge request inputs against the preferred-field allowlist. */
public final class MergeRequestValidator {
    private static final Set<String> SOURCE_FIELDS =
            Set.of(
                    "fullName",
                    "gender",
                    "birthDate",
                    "deathDate",
                    "deathAnniversary",
                    "lifeStatus",
                    "unknownName",
                    "biography",
                    "hometown",
                    "avatarUrl",
                    "generationLevel");

    private MergeRequestValidator() {}

    public static void checkDistinct(Long sourceId, Long targetId) {
        if (sourceId.equals(targetId)) {
            throw new BadRequestException("Choose two distinct profiles");
        }
    }

    public static void checkPreferredFields(Set<String> preferred) {
        if (!SOURCE_FIELDS.containsAll(preferred)) {
            throw new BadRequestException("Unsupported source field");
        }
    }
}
