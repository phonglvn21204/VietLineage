package com.company.project.module.subscription.repository;

import com.company.project.module.subscription.entity.SubscriptionSePayEvent;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionSePayEventRepository extends JpaRepository<SubscriptionSePayEvent, Long> {
    Optional<SubscriptionSePayEvent> findByEnvironmentAndBankAccountXidAndTransactionId(
            String environment, String bankAccountXid, String transactionId);
    List<SubscriptionSePayEvent> findByEnvironmentAndStateOrderByLastAttemptAtAscIdAsc(
            String environment, String state, Pageable page);
}
