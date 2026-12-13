package com.company.project.module.donation.support;

import com.company.project.module.donation.service.BankHubService;
import com.company.project.module.donation.service.SePayDonationService;
import com.company.project.module.donation.service.SePayReconciliationService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SePayBankWorkerDecisionTest {
    private final BankHubService bankHub = mock(BankHubService.class);
    private final SePayDonationService inbox = mock(SePayDonationService.class);
    private final SePayReconciliationService reconciliation = mock(SePayReconciliationService.class);

    @Test
    void refusesSubsecondRetryAndReconciliationIntervals() {
        assertThatThrownBy(() -> new SePayBankWorker(bankHub, inbox, reconciliation, 999, 60000))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SePayBankWorker(bankHub, inbox, reconciliation, 5000, 999))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lifecycleIsIdempotentAndStopsDedicatedExecutor() {
        var worker = new SePayBankWorker(bankHub, inbox, reconciliation, 60000, 60000);
        assertThat(worker.isRunning()).isFalse();
        worker.stop();
        worker.start();
        assertThat(worker.isRunning()).isTrue();
        worker.start();
        worker.stop();
        assertThat(worker.isRunning()).isFalse();
    }

    @Test
    void retryAndReconcileDispatchTheirBoundedBatches() {
        var worker = new SePayBankWorker(bankHub, inbox, reconciliation, 60000, 60000);
        worker.retry();
        worker.reconcile();
        verify(inbox).retryPending(100);
        verify(bankHub).retryPendingEvents(50);
        verify(reconciliation).sweep(10, 5);
    }

    @Test
    void providerOutageDefersOneSweepWithoutEscapingWorkerLoop() {
        var worker = new SePayBankWorker(bankHub, inbox, reconciliation, 60000, 60000);
        doThrow(new IllegalStateException("temporary")).when(inbox).retryPending(100);
        doThrow(new IllegalStateException("temporary")).when(reconciliation).sweep(10, 5);
        worker.retry();
        worker.reconcile();
    }
}
