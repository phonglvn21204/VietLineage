package com.company.project.module.subscription.repository;

import com.company.project.module.subscription.entity.Subscription;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {
    boolean existsByCode(String code);
    List<Subscription> findBySaleEnabledTrueOrderByIdAsc();
    Optional<Subscription> findByCodeAndSaleEnabledTrue(String code);
}
