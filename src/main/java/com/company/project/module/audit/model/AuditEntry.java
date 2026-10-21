package com.company.project.module.audit.model;

import java.util.Map;

/** Metadata chỉ gồm ID, version và mã trạng thái do domain lựa chọn. */
public record AuditEntry(Long actorId, String action, String entityType, Long entityId,
                         Map<String, ?> metadata) {
    public AuditEntry {
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }
}
