package com.company.project.module.audit.validator;

import com.company.project.module.audit.model.AuditEntry;

public final class AuditEntryValidator {
    public static final int MAX_DETAILS_BYTES = 4096;

    private AuditEntryValidator() {
    }

    public static void validate(AuditEntry entry) {
        if (entry == null || !code(entry.action(), 255) || !code(entry.entityType(), 255)
                || entry.entityId() == null || entry.entityId() <= 0
                || (entry.actorId() != null && entry.actorId() <= 0) || entry.metadata().size() > 32) {
            throw new IllegalArgumentException("Invalid audit entry");
        }
        for (var field : entry.metadata().entrySet()) {
            if (!field.getKey().matches("[a-z][A-Za-z0-9]{0,63}") || !scalar(field.getValue())) {
                throw new IllegalArgumentException("Invalid audit metadata");
            }
        }
    }

    private static boolean scalar(Object value) {
        return value instanceof Long || value instanceof Integer || value instanceof Boolean
                || (value instanceof String text && code(text, 128));
    }

    private static boolean code(String value, int maxLength) {
        return value != null && value.length() <= maxLength && value.matches("[A-Z][A-Z0-9_]*");
    }
}
