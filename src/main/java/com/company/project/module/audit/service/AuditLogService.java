package com.company.project.module.audit.service;

import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.model.AuditEntry;

public interface AuditLogService {
    AuditLog append(AuditEntry entry);
}
