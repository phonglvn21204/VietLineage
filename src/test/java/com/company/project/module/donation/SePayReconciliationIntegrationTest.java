package com.company.project.module.donation;

import com.company.project.module.donation.entity.SePayReconciliationCursor;
import com.company.project.module.donation.model.DonationWindow;
import com.company.project.common.integration.sepay.SePayIncomingTransaction;
import com.company.project.module.donation.model.SePayTransaction;
import com.company.project.module.donation.model.SePayTransactionPage;
import com.company.project.module.donation.repository.SePayReconciliationCursorRepository;
import com.company.project.module.donation.service.SePayDonationService;
import com.company.project.module.donation.service.SePayReconciliationService;
import com.company.project.module.donation.support.SePayBankAccountAccess;
import com.company.project.module.donation.support.SePayBankAccountAccess.ReconciliationAccount;
import com.company.project.module.donation.support.SePayBankHubClient;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest
@TestPropertySource(properties = {"app.donation.sepay.enabled=true", "app.donation.sepay.worker-enabled=false"})
class SePayReconciliationIntegrationTest {
    @MockBean private SePayBankAccountAccess accountAccess;
    @MockBean private SePayBankHubClient client;
    @MockBean private SePayDonationService inbox;
    @Autowired private SePayReconciliationService reconciler;
    @Autowired private SePayReconciliationCursorRepository cursors;
    private ReconciliationAccount account;

    @BeforeEach
    void providers() {
        account = new ReconciliationAccount("SANDBOX", "synthetic-company", UUID.randomUUID().toString(), 1L);
        when(accountAccess.reconciliationAccounts()).thenReturn(List.of(account));
        AtomicLong eventIds = new AtomicLong();
        when(inbox.receive(any())).thenAnswer(call -> eventIds.incrementAndGet());
    }

    @Test
    void boundedSweepResumesNextPageAndOverlapsCompletedWindow() {
        when(client.listTransactions(eq(account.companyId()), eq(account.bankAccountXid()), any(), any(), eq(1), eq(100)))
                .thenAnswer(call -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                    return page(1, true, item("first"));
                });
        when(client.listTransactions(eq(account.companyId()), eq(account.bankAccountXid()), any(), any(), eq(2), eq(100)))
                .thenReturn(page(2, false, item("second")));
        assertThat(reconciler.sweep(1, 1)).isEqualTo(1);
        SePayReconciliationCursor first = cursor();
        assertThat(first.getNextPage()).isEqualTo(2);
        assertThat(first.getWindowFrom()).isEqualTo(today().minusDays(1));
        assertThat(first.getWindowTo()).isEqualTo(today());
        assertThat(first.getLeaseToken()).isNull();
        assertThat(first.getLastCompletedThrough()).isNull();
        assertThat(reconciler.sweep(1, 1)).isEqualTo(1);
        SePayReconciliationCursor completed = cursor();
        assertThat(completed.getWindowFrom()).isNull();
        assertThat(completed.getWindowTo()).isNull();
        assertThat(completed.getNextPage()).isEqualTo(1);
        assertThat(completed.getLastCompletedThrough()).isEqualTo(today());
        assertThat(reconciler.sweep(1, 1)).isEqualTo(1);
        assertThat(cursor().getWindowFrom()).isEqualTo(today().minusDays(1));
        verify(client, times(2)).listTransactions(account.companyId(), account.bankAccountXid(), today().minusDays(1), today(), 1, 100);
        verify(inbox, times(3)).receive(any());
    }

    @Test
    void failedPageKeepsItsPositionAndDoesNotReplayAlreadyCheckpointedPages() {
        when(client.listTransactions(eq(account.companyId()), eq(account.bankAccountXid()), any(), any(), eq(1), eq(100)))
                .thenReturn(page(1, true, item("first")));
        when(client.listTransactions(eq(account.companyId()), eq(account.bankAccountXid()), any(), any(), eq(2), eq(100)))
                .thenThrow(new IllegalStateException("synthetic provider failure")).thenReturn(page(2, false, item("second")));
        assertThat(reconciler.sweep(1, 2)).isEqualTo(1);
        assertThat(cursor().getNextPage()).isEqualTo(2);
        assertThat(cursor().getLeaseToken()).isNull();
        assertThat(reconciler.sweep(1, 2)).isEqualTo(1);
        verify(client).listTransactions(account.companyId(), account.bankAccountXid(), today().minusDays(1), today(), 1, 100);
        verify(client, times(2)).listTransactions(account.companyId(), account.bankAccountXid(), today().minusDays(1), today(), 2, 100);
    }

    @Test
    void partiallyAdmittedPageReplaysBeforeAdvancingCursor() {
        when(client.listTransactions(any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(page(1, false, item("first"), item("second")));
        AtomicBoolean fail = new AtomicBoolean(true);
        when(inbox.receive(any())).thenAnswer(call -> {
            SePayIncomingTransaction item = call.getArgument(0);
            if ("second".equals(item.transactionId()) && fail.getAndSet(false)) {
                throw new IllegalStateException("synthetic admission failure");
            }
            return 1L;
        });
        assertThat(reconciler.sweep(1, 1)).isZero();
        assertThat(cursor().getNextPage()).isEqualTo(1);
        assertThat(cursor().getLastCompletedThrough()).isNull();
        assertThat(reconciler.sweep(1, 1)).isEqualTo(1);
        assertThat(cursor().getLastCompletedThrough()).isEqualTo(today());
        verify(inbox, times(4)).receive(any());
        verify(inbox, times(3)).process(anyLong());
    }

    @Test
    void liveLeasePreventsConcurrentFetchAndExpiredLeaseCanBeTakenOver() {
        SePayReconciliationCursor cursor = cursors.saveAndFlush(SePayReconciliationCursor.builder().environment("SANDBOX")
                .bankAccountXid(account.bankAccountXid()).companyId(account.companyId()).windowFrom(today().minusDays(1))
                .windowTo(today()).leaseToken(UUID.randomUUID().toString()).leaseUntil(Instant.now().plusSeconds(60)).build());
        assertThat(reconciler.sweep(1, 1)).isZero();
        verifyNoInteractions(client);
        cursor.setLeaseUntil(Instant.now().minusSeconds(1));
        cursors.saveAndFlush(cursor);
        when(client.listTransactions(any(), any(), any(), any(), anyInt(), anyInt())).thenReturn(page(1, false));
        assertThat(reconciler.sweep(1, 1)).isEqualTo(1);
        assertThat(cursor().getLeaseToken()).isNull();
    }

    @Test
    void staleWorkerCannotCheckpointAfterAnotherWorkerReplacesLease() {
        when(client.listTransactions(any(), any(), any(), any(), anyInt(), anyInt())).thenAnswer(call -> {
            SePayReconciliationCursor cursor = cursor();
            cursor.setLeaseToken("replacement-worker");
            cursor.setLeaseUntil(Instant.now().plusSeconds(60));
            cursors.saveAndFlush(cursor);
            return page(1, true, item("first"));
        });
        assertThat(reconciler.sweep(1, 1)).isZero();
        assertThat(cursor().getNextPage()).isEqualTo(1);
        assertThat(cursor().getLeaseToken()).isEqualTo("replacement-worker");
        verify(inbox).receive(any());
    }

    @Test
    void oldestAccountRunsFirstAndProviderAccountMismatchDoesNotAdvance() {
        ReconciliationAccount recent = new ReconciliationAccount("SANDBOX", "synthetic-company", UUID.randomUUID().toString(), 2L);
        cursors.saveAndFlush(SePayReconciliationCursor.builder().environment("SANDBOX").bankAccountXid(recent.bankAccountXid())
                .companyId(recent.companyId()).lastAttemptAt(Instant.now()).build());
        when(accountAccess.reconciliationAccounts()).thenReturn(List.of(recent, account));
        when(client.listTransactions(any(), any(), any(), any(), anyInt(), anyInt())).thenReturn(page(1, false,
                new SePayTransaction("wrong-account", now(), "other-account", account.companyId(), "MB", "000123",
                        null, null, null, "credit", BigDecimal.TEN, "Synthetic transfer", null)));
        assertThat(reconciler.sweep(1, 1)).isZero();
        assertThat(cursor().getLastAttemptAt()).isNotNull();
        assertThat(cursor().getNextPage()).isEqualTo(1);
        verify(client).listTransactions(account.companyId(), account.bankAccountXid(), today().minusDays(1), today(), 1, 100);
        verifyNoInteractions(inbox);
    }

    private SePayReconciliationCursor cursor() {
        return cursors.findByEnvironmentAndBankAccountXid("SANDBOX", account.bankAccountXid()).orElseThrow();
    }

    private SePayTransactionPage page(int number, boolean more, SePayTransaction... items) {
        return new SePayTransactionPage(List.of(items), number, 100, items.length, more, more ? number + 1 : number);
    }

    private SePayTransaction item(String transactionId) {
        return new SePayTransaction(transactionId, now(), account.bankAccountXid(), account.companyId(), "MB", "000123",
                null, null, null, "credit", BigDecimal.TEN, "Synthetic transfer", null);
    }

    private LocalDate today() {
        return LocalDate.now(DonationWindow.BUSINESS_ZONE);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(DonationWindow.BUSINESS_ZONE).withNano(0);
    }
}
