package com.company.project.module.audit.validator;

import com.company.project.common.exception.ValidationException;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

/** Bounds for platform-admin audit read parameters; pure input validation. */
public final class AdminAuditInput {
    private AdminAuditInput() {
    }

    public static void page(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > 100000) {
            throw invalid();
        }
    }

    public static String action(String action) {
        if (action == null) {
            return null;
        }
        if (action.isBlank() || action.length() > 100
                || !action.matches("[A-Za-z][A-Za-z0-9_]*")) {
            throw invalid();
        }
        return action;
    }

    public static String entityType(String type) {
        if (type == null) {
            return null;
        }
        if (type.isBlank() || type.length() > 80 || !type.matches("[A-Za-z][A-Za-z0-9_]*")) {
            throw invalid();
        }
        return type;
    }

    public static Long identifier(Long value) {
        if (value != null && value < 1) {
            throw invalid();
        }
        return value;
    }

    public static LocalDateTime time(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            LocalDateTime value = LocalDateTime.parse(raw);
            if (value.getYear() < 2000 || value.getYear() > 2999) {
                throw invalid();
            }
            return value;
        } catch (DateTimeParseException ex) {
            throw invalid();
        }
    }

    private static ValidationException invalid() {
        throw new ValidationException("Invalid admin audit request");
    }
}
