package com.company.project.module.eventfinance.repository;

import com.company.project.module.eventfinance.entity.EventFinanceEntry;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventFinanceEntryRepository extends JpaRepository<EventFinanceEntry, Long> {
    boolean existsByClanIdAndMethodAndReferenceValue(
            Long clanId, String method, String referenceValue);

    Page<EventFinanceEntry> findByPlanId(Long planId, Pageable pageable);

    boolean existsByProofId(Long proofId);
}
