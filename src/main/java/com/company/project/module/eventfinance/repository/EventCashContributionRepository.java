package com.company.project.module.eventfinance.repository;

import com.company.project.module.eventfinance.entity.EventCashContribution;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EventCashContributionRepository
        extends JpaRepository<EventCashContribution, Long> {
    boolean existsByClanIdAndReceiptNumber(Long clanId, String receiptNumber);

    Page<EventCashContribution> findByPlanId(Long planId, Pageable pageable);

    Page<EventCashContribution> findByPlanIdAndDonorId(
            Long planId, Long donorId, Pageable pageable);

    Optional<EventCashContribution> findByIdAndPlanId(Long id, Long planId);
}
