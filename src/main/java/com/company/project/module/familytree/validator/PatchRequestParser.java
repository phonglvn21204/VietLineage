package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Strict JSON parsing configuration shared by patch and proposal payloads. */
public final class PatchRequestParser {
    private PatchRequestParser() {}

    public static ObjectMapper strict(ObjectMapper base, boolean failOnNullPrimitives) {
        var strict =
                base.copy()
                        .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                        .enable(
                                DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                                DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS);
        if (failOnNullPrimitives) {
            strict.enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
        }
        return strict;
    }

    public static <T> T parse(
            ObjectMapper base,
            JsonNode tree,
            boolean failOnNullPrimitives,
            Class<T> type,
            String message) {
        try {
            return strict(base, failOnNullPrimitives).treeToValue(tree, type);
        } catch (Exception ex) {
            throw new BadRequestException(message);
        }
    }
}
