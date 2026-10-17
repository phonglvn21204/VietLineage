package com.company.project.module.moderation;

import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.moderation.entity.Report;
import com.company.project.module.moderation.enums.ReportReviewAvailability;
import com.company.project.module.moderation.mapper.ReportMapper;
import com.company.project.module.moderation.support.ReportQuotaLedger;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.util.AopTestUtils;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

class ReportRollbackIntegrationTest extends ReportIntegrationFixture {
    @SpyBean private AuditLogRepository audits;
    @SpyBean private ReportQuotaLedger ledger;
    @SpyBean private ReportMapper mapper;

    @Test
    void failureAfterChargeInsertRollsBackTheEntireCommandAndRetryChargesOnce() throws Exception {
        Map<String, Object> body = createBody(memberTarget());
        doAnswer(call -> {
            call.callRealMethod();
            throw new IllegalStateException("Synthetic failure after accounting");
        }).when(AopTestUtils.<ReportQuotaLedger>getUltimateTargetObject(ledger))
                .append(anyLong(), anyLong(), anyLong(), any());
        error(reader, "POST", reportBase, body, 500, "REPORT_INTERNAL_ERROR");
        assertThat(reportCount()).isZero();
        assertThat(actorCharges()).isZero();
        reset(AopTestUtils.<ReportQuotaLedger>getUltimateTargetObject(ledger));
        submit(reader, body);
        assertThat(actorCharges()).isEqualTo(1);
    }

    @Test
    void projectionFailureAfterCommitKeepsChargeAndRetryDoesNotAddOne() throws Exception {
        Map<String, Object> body = createBody(memberTarget());
        doThrow(new IllegalStateException("Synthetic response failure")).when(mapper)
                .receipt(any(Report.class), any(ReportReviewAvailability.class));
        error(reader, "POST", reportBase, body, 500, "REPORT_INTERNAL_ERROR");
        assertThat(reportCount()).isEqualTo(1);
        assertThat(actorCharges()).isEqualTo(1);
        reset(mapper);
        send(reader, "POST", reportBase, body, 200);
        assertThat(actorCharges()).isEqualTo(1);
    }

    private long actorCharges() {
        return new TransactionTemplate(transactions).execute(status ->
                em.createQuery("select count(c) from ReportQuotaCharge c where c.actorId=:actor", Long.class)
                        .setParameter("actor", reader.getId()).getSingleResult());
    }

    @Test
    void failedAuditRollsBackCreateAndKeyCanBeRetriedWithoutFakeReplay() throws Exception {
        Map<String, Object> body = createBody(memberTarget());
        doThrow(new IllegalStateException("SYNTHETIC-SENSITIVE-FAILURE")).when(audits).saveAndFlush(any(AuditLog.class));
        error(reader, "POST", reportBase, body, 500, "REPORT_INTERNAL_ERROR");
        assertThat(reportCount()).isZero();
        Long charges = new TransactionTemplate(transactions).execute(status ->
                em.createQuery("select count(c) from ReportQuotaCharge c where c.actorId=:actor", Long.class)
                        .setParameter("actor", reader.getId()).getSingleResult());
        assertThat(charges).isZero();
        reset(audits);
        submit(reader, body);
        assertThat(reportCount()).isEqualTo(1);
    }

    @Test
    void unrelatedIntegrityFailureIsNotConvertedToConflictOrLoggedWithSqlText() throws Exception {
        doThrow(new DataIntegrityViolationException("SYNTHETIC-SENSITIVE-DB-FAILURE")).when(audits).saveAndFlush(any(AuditLog.class));
        error(reader, "POST", reportBase, createBody(memberTarget()), 500, "REPORT_INTERNAL_ERROR");
        assertThat(reportCount()).isZero();
    }

    @Test
    void failedReviewAuditRollsBackStatusVersionAndHistory() throws Exception {
        long id = submit();
        doThrow(new IllegalStateException("SYNTHETIC-SENSITIVE-FAILURE")).when(audits).saveAndFlush(any(AuditLog.class));
        error(owner, "POST", managed(id) + "/start-review", Map.of("expectedVersion", 0, "expectedTargetVersion", 0), 500, "REPORT_INTERNAL_ERROR");
        assertThat(report(id).getVersion()).isZero();
        assertThat(report(id).getStatus().name()).isEqualTo("PENDING");
        assertThat(history(id)).hasSize(1);
    }
}
