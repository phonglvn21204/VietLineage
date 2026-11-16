package com.company.project.module.donation.support;

import com.company.project.module.donation.service.BankHubService;
import com.company.project.module.donation.service.SePayDonationService;
import com.company.project.module.donation.service.SePayReconciliationService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/** Dedicated executors keep provider latency away from Event reminders and other application schedulers. */
@Component
@ConditionalOnProperty(prefix = "app.donation.sepay", name = {"enabled", "worker-enabled"}, havingValue = "true")
@Slf4j
public class SePayBankWorker implements SmartLifecycle {
    private final BankHubService bankHub;
    private final SePayDonationService inbox;
    private final SePayReconciliationService reconciliation;
    private final long retryDelay;
    private final long reconciliationDelay;
    private volatile ScheduledExecutorService executor;

    public SePayBankWorker(BankHubService bankHub, SePayDonationService inbox, SePayReconciliationService reconciliation,
            @Value("${app.donation.sepay.worker-delay-ms:5000}") long retryDelay,
            @Value("${app.donation.sepay.reconciliation-delay-ms:60000}") long reconciliationDelay) {
        if (retryDelay < 1000 || reconciliationDelay < 1000) {
            throw new IllegalArgumentException("Donation bank worker delay must be at least one second");
        }
        this.bankHub = bankHub;
        this.inbox = inbox;
        this.reconciliation = reconciliation;
        this.retryDelay = retryDelay;
        this.reconciliationDelay = reconciliationDelay;
    }

    @Override
    public synchronized void start() {
        if (isRunning()) {
            return;
        }
        AtomicInteger number = new AtomicInteger();
        executor = Executors.newScheduledThreadPool(2, work -> {
            Thread thread = new Thread(work, "donation-bank-" + number.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleWithFixedDelay(this::retry, retryDelay, retryDelay, TimeUnit.MILLISECONDS);
        executor.scheduleWithFixedDelay(this::reconcile, reconciliationDelay, reconciliationDelay, TimeUnit.MILLISECONDS);
    }

    void retry() {
        try {
            inbox.retryPending(100);
            bankHub.retryPendingEvents(50);
        } catch (RuntimeException ex) {
            log.warn("Donation bank inbox retry deferred: type={}", ex.getClass().getSimpleName());
        }
    }

    void reconcile() {
        try {
            reconciliation.sweep(10, 5);
        } catch (RuntimeException ex) {
            log.warn("Donation bank history retry deferred: type={}", ex.getClass().getSimpleName());
        }
    }

    @Override
    public synchronized void stop() {
        ScheduledExecutorService current = executor;
        executor = null;
        if (current != null) {
            current.shutdownNow();
            try {
                current.awaitTermination(15, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public boolean isRunning() {
        ScheduledExecutorService current = executor;
        return current != null && !current.isShutdown();
    }
}
