package com.company.project.module.eventfinance.repository;

import com.company.project.module.eventfinance.entity.EventBudgetItem;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventBudgetItemRepository extends JpaRepository<EventBudgetItem, Long> {
    List<EventBudgetItem> findByPlanIdOrderByPosition(Long planId);

    void deleteByPlanId(Long planId);
}
