package com.company.project.module.audit.dto.response;

import java.time.LocalDateTime;

/**
 * Read-only audit row. `details` was capped at write time; no caller input is
 * parsed back. This endpoint must never append rows.
 */
public record AdminAuditLogResponse(Long id, Long actorId, String action, String entityType, Long entityId,
        String details, LocalDateTime createdAt) {
}
