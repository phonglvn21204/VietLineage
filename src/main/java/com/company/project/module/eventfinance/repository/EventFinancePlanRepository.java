package com.company.project.module.eventfinance.repository;

import com.company.project.module.eventfinance.entity.EventFinancePlan;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EventFinancePlanRepository extends JpaRepository<EventFinancePlan, Long> {
    Optional<EventFinancePlan> findByEventIdAndClanId(Long eventId, Long clanId);

    boolean existsByEventId(Long eventId);
}
