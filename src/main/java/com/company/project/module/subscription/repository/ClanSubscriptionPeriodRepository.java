package com.company.project.module.subscription.repository;

import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClanSubscriptionPeriodRepository extends JpaRepository<ClanSubscriptionPeriod, Long> {
    @Query("select p from ClanSubscriptionPeriod p where p.clan.id = :clanId and p.startsAt <= :at and p.endsAt > :at")
    Optional<ClanSubscriptionPeriod> current(@Param("clanId") Long clanId, @Param("at") Instant at);

    Optional<ClanSubscriptionPeriod> findFirstByClanIdOrderByEndsAtDesc(Long clanId);
    boolean existsByOrderId(Long orderId);
}
