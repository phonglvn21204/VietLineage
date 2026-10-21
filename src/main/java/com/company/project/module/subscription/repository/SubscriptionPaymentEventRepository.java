package com.company.project.module.subscription.repository;

import com.company.project.module.subscription.entity.SubscriptionPaymentEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionPaymentEventRepository extends JpaRepository<SubscriptionPaymentEvent, Long> {
    boolean existsByEventDigest(String digest);
}
