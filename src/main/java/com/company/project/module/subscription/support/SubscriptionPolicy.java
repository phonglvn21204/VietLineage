package com.company.project.module.subscription.support;

import com.company.project.module.subscription.entity.SubscriptionSettings;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.repository.SubscriptionSettingsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SubscriptionPolicy {
    private final SubscriptionSettingsRepository settings;

    public SubscriptionSettings current() {
        return settings.findById(1L).orElseThrow(SubscriptionException::payment);
    }
}
