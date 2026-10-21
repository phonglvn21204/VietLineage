package com.company.project.module.subscription.repository;

import com.company.project.module.subscription.entity.SubscriptionProperty;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionPropertyRepository extends JpaRepository<SubscriptionProperty, Long> {
    List<SubscriptionProperty> findBySubscriptionId(Long subscriptionId);
}
