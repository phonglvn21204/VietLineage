package com.company.project.module.subscription.repository;

import com.company.project.module.subscription.entity.SubscriptionSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionSettingsRepository extends JpaRepository<SubscriptionSettings, Long> {
}
