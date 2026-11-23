package com.company.project.module.subscription.support;

import com.company.project.module.subscription.service.SubscriptionSePayService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.subscription.sepay", name = {"enabled", "worker-enabled"}, havingValue = "true")
@Slf4j
public class SubscriptionSePayWorker {
    private final SubscriptionSePayService service;

    @Scheduled(fixedDelayString = "${app.subscription.sepay.worker-delay-ms:5000}")
    public void retry() {
        try {
            service.retryPending();
        } catch (RuntimeException ex) {
            log.warn("Subscription SePay retry deferred: type={}", ex.getClass().getSimpleName());
        }
    }
}
