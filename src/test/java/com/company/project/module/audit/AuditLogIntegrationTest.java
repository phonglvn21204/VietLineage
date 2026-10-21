package com.company.project.module.audit;

import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.event.EventIntegrationFixture;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditLogIntegrationTest extends EventIntegrationFixture {
    @Autowired private AuditLogService writer;
    @Autowired private AuditLogRepository audits;

    @Test
    void requiresWritableCallerTransaction() {
        AuditEntry entry = new AuditEntry(owner.getId(), "TEST_WRITE", "CLAN", clan.getId(), Map.of("version", 0L));
        assertThatThrownBy(() -> writer.append(entry)).isInstanceOf(IllegalTransactionStateException.class);
        TransactionTemplate readOnly = new TransactionTemplate(transactions);
        readOnly.setReadOnly(true);
        assertThatThrownBy(() -> readOnly.execute(status -> writer.append(entry)))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void resolvesActorAndPreservesExactReportJsonAndAnonymousActor() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var userAudit = writer.append(new AuditEntry(owner.getId(), "REPORT_SUBMITTED", "REPORT", 1L,
                    Map.of("version", 2L)));
            assertThat(userAudit.getActor().getId()).isEqualTo(owner.getId());
            assertThat(userAudit.getDetails()).isEqualTo("{\"version\":2}");
            var machineAudit = writer.append(new AuditEntry(null, "SUBSCRIPTION_PAYMENT_APPLIED",
                    "SUBSCRIPTION_ORDER", 1L, Map.of("source", "VNPAY")));
            assertThat(machineAudit.getActor()).isNull();
            status.setRollbackOnly();
        });
    }

    @Test
    void rollbackRemovesAuditWithBusinessMutation() {
        long baseline = audits.count();
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            writer.append(new AuditEntry(owner.getId(), "TEST_WRITE", "CLAN", clan.getId(), Map.of()));
            throw new IllegalStateException("Business mutation failed");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(audits.count()).isEqualTo(baseline);
    }

    @Test
    void rejectsUnstructuredPrivateOrOversizedMetadataBeforePersisting() {
        long baseline = audits.count();
        for (Object value : new Object[] {owner, Map.of("nested", 1), "https://private.test/secret", "Private name"}) {
            assertThatThrownBy(() -> new TransactionTemplate(transactions).execute(status -> writer.append(
                    new AuditEntry(null, "TEST_WRITE", "CLAN", clan.getId(), Map.of("value", value)))))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        Map<String, Object> large = new LinkedHashMap<>();
        for (int i = 0; i < 32; i++) {
            large.put("field" + i, "A".repeat(128));
        }
        assertThatThrownBy(() -> new TransactionTemplate(transactions).execute(status -> writer.append(
                new AuditEntry(null, "TEST_WRITE", "CLAN", clan.getId(), large))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("size limit");
        assertThat(audits.count()).isEqualTo(baseline);
    }
}
