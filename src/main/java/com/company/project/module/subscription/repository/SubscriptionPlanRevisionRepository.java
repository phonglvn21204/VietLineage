package com.company.project.module.subscription.repository;

import com.company.project.module.subscription.entity.SubscriptionPlanRevision;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionPlanRevisionRepository extends JpaRepository<SubscriptionPlanRevision, Long> {
    Page<SubscriptionPlanRevision> findByPlanId(Long planId, Pageable page);
}
