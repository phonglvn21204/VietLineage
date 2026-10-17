package com.company.project.module.moderation;

import com.company.project.module.moderation.entity.ReportQuotaCharge;
import com.company.project.module.moderation.entity.ReportQuotaState;
import com.company.project.module.moderation.support.ReportQuotaLedger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportQuotaAccountingIntegrationTest extends ReportIntegrationFixture {
    @Autowired private ReportQuotaLedger ledger;

    @Test
    void newCaseHasOneCanonicalChargeAndReplayDoesNotAddUsage() throws Exception {
        Map<String, Object> body = createBody(memberTarget());
        long id = submit(reader, body);
        send(reader, "POST", reportBase, body, 200);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            ReportQuotaCharge charge = em.find(ReportQuotaCharge.class, id);
            assertThat(charge).isNotNull();
            assertThat(charge.getActorId()).isEqualTo(reader.getId());
            assertThat(charge.getClanId()).isEqualTo(clan.getId());
            assertThat(charge.getStoreId()).isEqualTo((short) 1);
            assertThat(charge.getAdmittedAt()).isNotNull();
            assertThat(em.createQuery("select count(c) from ReportQuotaCharge c where c.reportId=:id", Long.class)
                    .setParameter("id", id).getSingleResult()).isEqualTo(1);
            assertThat(em.find(ReportQuotaState.class, (short) 1).getMode()).isEqualTo("CLOSED");
        });
    }

    @Test
    void accountingCannotOpenItsOwnTransactionOrCommitIndependently() {
        assertThatThrownBy(ledger::lockAdmission).isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> ledger.append(1, 1, 1, Instant.now()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
