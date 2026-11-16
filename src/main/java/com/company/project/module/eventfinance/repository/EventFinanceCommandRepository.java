package com.company.project.module.eventfinance.repository;

import com.company.project.module.eventfinance.entity.EventFinanceCommand;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EventFinanceCommandRepository extends JpaRepository<EventFinanceCommand, Long> {
    Page<EventFinanceCommand> findByPlanId(Long planId, Pageable pageable);

    Optional<EventFinanceCommand> findByActorIdAndIdempotencyKey(
            Long actorId, String idempotencyKey);
}
