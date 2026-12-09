package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.SuccessionPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface SuccessionPlanRepository extends JpaRepository<SuccessionPlan, Long> {
    Optional<SuccessionPlan> findByClanIdAndScopeKey(Long clanId, String scopeKey);
}
