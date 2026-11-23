package com.company.project.module.subscription.service;

import com.company.project.common.integration.sepay.SePayIncomingTransaction;

public interface SubscriptionSePayService {
    Long receive(SePayIncomingTransaction transaction);
    void process(Long id);
    void retryPending();
}
