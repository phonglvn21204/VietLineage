package com.company.project.module.audit.service.impl;

import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.audit.validator.AuditEntryValidator;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class AuditLogServiceImpl implements AuditLogService {
    private final AuditLogRepository audits;
    private final EntityManager em;
    private final ObjectMapper json;

    @Override
    public AuditLog append(AuditEntry entry) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalTransactionStateException("Audit requires a writable business transaction");
        }
        AuditEntryValidator.validate(entry);
        String details;
        try {
            // Report's deferred DB constraint requires compact, byte-compatible version JSON.
            details = json.writer().without(SerializationFeature.INDENT_OUTPUT).writeValueAsString(entry.metadata());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Unable to serialize audit metadata");
        }
        if (details.getBytes(StandardCharsets.UTF_8).length > AuditEntryValidator.MAX_DETAILS_BYTES) {
            throw new IllegalArgumentException("Audit metadata exceeds size limit");
        }
        return audits.saveAndFlush(AuditLog.builder()
                .actor(entry.actorId() == null ? null : em.getReference(User.class, entry.actorId()))
                .action(entry.action()).entityType(entry.entityType()).entityId(entry.entityId())
                .details(details).build());
    }
}
