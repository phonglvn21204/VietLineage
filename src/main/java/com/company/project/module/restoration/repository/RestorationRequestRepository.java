package com.company.project.module.restoration.repository;

import com.company.project.module.restoration.entity.RestorationRequest;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RestorationRequestRepository extends JpaRepository<RestorationRequest, Long>,
        JpaSpecificationExecutor<RestorationRequest> {
    Optional<RestorationRequest> findByClanIdAndRequesterIdAndIdempotencyKey(Long clanId, Long requesterId, String key);
    long countByClanIdAndSubscriptionPeriodIdAndQuotaState(Long clanId, Long periodId, RestorationQuotaState state);
    long countByClanIdAndSubscriptionPeriodIdIsNullAndQuotaState(Long clanId, RestorationQuotaState state);
    boolean existsByClanIdAndStatusInAndQuotaState(Long clanId, Collection<RestorationStatus> states, RestorationQuotaState quota);
    @Query("select r.id from RestorationRequest r where r.clanId is not null and r.status=:status "
            + "and (r.nextAttemptAt is null or r.nextAttemptAt<=:at) "
            + "and (r.leaseUntil is null or r.leaseUntil<=:at) order by r.id")
    List<Long> pending(@Param("status") RestorationStatus status, @Param("at") Instant at, Pageable page);
    @Query("select r.id from RestorationRequest r where r.clanId is not null and r.status in :states "
            + "and r.dispatchedAt<:before and (r.nextAttemptAt is null or r.nextAttemptAt<=:at) "
            + "order by coalesce(r.nextAttemptAt,r.dispatchedAt),r.id")
    List<Long> unsettled(@Param("states") Collection<RestorationStatus> states,
            @Param("before") Instant before, @Param("at") Instant at, Pageable page);
}
