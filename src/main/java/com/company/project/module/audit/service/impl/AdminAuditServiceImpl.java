package com.company.project.module.audit.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.common.security.PlatformAdminAccess;
import com.company.project.module.audit.dto.response.AdminAuditLogResponse;
import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.audit.service.AdminAuditService;
import com.company.project.module.audit.validator.AdminAuditInput;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
// The admin gate holds a user-row lock, which PostgreSQL forbids in read-only transactions.
@Transactional
public class AdminAuditServiceImpl implements AdminAuditService {
    private final PlatformAdminAccess access;
    private final AuditLogRepository audits;

    @Override
    public PageResponse<AdminAuditLogResponse> logs(int page, int size, Long actorId, String entityType, String action,
            Long entityId, LocalDateTime from, LocalDateTime to) {
        access.require();
        AdminAuditInput.page(page, size);
        AdminAuditInput.action(action);
        AdminAuditInput.entityType(entityType);
        AdminAuditInput.identifier(actorId);
        AdminAuditInput.identifier(entityId);
        if (from != null && to != null && from.isAfter(to)) {
            throw new com.company.project.common.exception.ValidationException("Invalid admin audit request");
        }
        var rows = audits.searchForAdministration(actorId, entityType, action,
                entityId, from, to, PageRequest.of(page, size, Sort.by("id").descending()));
        return PageResponse.from(rows, rows.getContent().stream().map(this::response).toList());
    }

    private AdminAuditLogResponse response(AuditLog audit) {
        Long actorId = audit.getActor() == null ? null : audit.getActor().getId();
        return new AdminAuditLogResponse(audit.getId(), actorId, audit.getAction(), audit.getEntityType(),
                audit.getEntityId(), audit.getDetails(), audit.getCreatedAt());
    }
}
