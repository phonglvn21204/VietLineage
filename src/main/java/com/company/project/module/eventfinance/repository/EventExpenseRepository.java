package com.company.project.module.eventfinance.repository;

import com.company.project.module.eventfinance.entity.EventExpense;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EventExpenseRepository extends JpaRepository<EventExpense, Long> {
    Page<EventExpense> findByPlanIdAndStateIn(Long planId, List<String> states, Pageable pageable);

    Page<EventExpense> findByPlanId(Long planId, Pageable pageable);

    Optional<EventExpense> findByIdAndPlanId(Long id, Long planId);
}
