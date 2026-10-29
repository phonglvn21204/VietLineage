package com.company.project.module.audit.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.audit.dto.response.AdminAuditLogResponse;
import java.time.LocalDateTime;

/** Read-only platform-admin audit query. No append and no mutation here. */
public interface AdminAuditService {

    PageResponse<AdminAuditLogResponse> logs(int page, int size, Long actorId, String entityType, String action,
            Long entityId, LocalDateTime from, LocalDateTime to);
}
