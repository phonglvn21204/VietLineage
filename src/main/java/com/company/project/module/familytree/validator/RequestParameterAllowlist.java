package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;

import java.util.Map;
import java.util.Set;

/** Rejects unsupported or unbindable query parameters before the service layer. */
public final class RequestParameterAllowlist {
    private RequestParameterAllowlist() {}

    public static void allow(Map<String, String> parameters, Set<String> allowed, String message) {
        if (!allowed.containsAll(parameters.keySet())) {
            throw new BadRequestException(message);
        }
    }

    public static void requireBound(
            Map<String, String> parameters, String name, Object value, String message) {
        if (parameters.containsKey(name) && value == null) {
            throw new BadRequestException(message);
        }
    }
}
