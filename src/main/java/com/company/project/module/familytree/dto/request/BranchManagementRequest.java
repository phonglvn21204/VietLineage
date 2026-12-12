package com.company.project.module.familytree.dto.request;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.JsonNode;

public record BranchManagementRequest(long expectedVersion, boolean enabled) {
    public static BranchManagementRequest fromJson(JsonNode body) {
        if (body == null || !body.isObject() || body.size() != 2
                || !body.has("expectedVersion") || !body.get("expectedVersion").isIntegralNumber()
                || !body.get("expectedVersion").canConvertToLong() || body.get("expectedVersion").longValue() < 0
                || !body.has("enabled") || !body.get("enabled").isBoolean()) {
            throw new BadRequestException("Provide expectedVersion and enabled");
        }
        return new BranchManagementRequest(body.get("expectedVersion").longValue(), body.get("enabled").booleanValue());
    }
}
