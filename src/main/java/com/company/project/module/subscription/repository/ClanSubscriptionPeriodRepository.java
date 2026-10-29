package com.company.project.module.subscription.repository;

import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClanSubscriptionPeriodRepository extends JpaRepository<ClanSubscriptionPeriod, Long> {
    @Query("select p from ClanSubscriptionPeriod p where p.clan.id = :clanId and p.startsAt <= :at and p.endsAt > :at")
    Optional<ClanSubscriptionPeriod> current(@Param("clanId") Long clanId, @Param("at") Instant at);

    Optional<ClanSubscriptionPeriod> findFirstByClanIdOrderByEndsAtDesc(Long clanId);
    boolean existsByOrderId(Long orderId);
    Optional<ClanSubscriptionPeriod> findByOrderId(Long orderId);

    /** Bounded admin listing of periods that are still active or in the future. */
    List<ClanSubscriptionPeriod> findFirst21ByClanIdAndEndsAtAfterOrderByStartsAtAsc(Long clanId, Instant after);
}
