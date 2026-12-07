package com.company.project.module.subscription.repository;

import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubscriptionOrderRepository extends JpaRepository<SubscriptionOrder, Long> {
    Optional<SubscriptionOrder> findByBuyerIdAndIdempotencyKey(Long buyerId, String idempotencyKey);
    Optional<SubscriptionOrder> findByClanIdAndOrderState(Long clanId, SubscriptionOrderState state);
    Optional<SubscriptionOrder> findByIdAndBuyerIdAndOrderStateIsNotNull(Long id, Long buyerId);
    Optional<SubscriptionOrder> findByIdAndClanIdAndOrderStateIsNotNull(Long id, Long clanId);
    Optional<SubscriptionOrder> findByIdAndOrderStateIsNotNull(Long id);
    Page<SubscriptionOrder> findByBuyerIdAndOrderStateIsNotNull(Long buyerId, Pageable pageable);
    Page<SubscriptionOrder> findByClanIdAndOrderStateIsNotNull(Long clanId, Pageable pageable);
    Optional<SubscriptionOrder> findByOrderCode(String orderCode);
    boolean existsByProviderTransactionNo(String transactionNo);

    @Query("select coalesce(sum(o.maxRetroRestorationsSnapshot), 0) from SubscriptionOrder o "
            + "where o.restorationPeriod.id = :periodId and o.orderState = :state")
    Long sumRestorationCredits(@Param("periodId") Long periodId, @Param("state") SubscriptionOrderState state);

    @Query("select coalesce(sum(o.maxRetroRestorationsSnapshot), 0) from SubscriptionOrder o "
            + "where o.clan.id = :clanId and o.restorationPeriod is null and o.maxTreesSnapshot = 0 "
            + "and o.maxMembersSnapshot = 0 and o.maxRetroRestorationsSnapshot > 0 and o.orderState = :state")
    Long sumStandaloneRestorationCredits(@Param("clanId") Long clanId,
            @Param("state") SubscriptionOrderState state);

    @Query("select o.clan.id from SubscriptionOrder o where o.orderCode = :code and o.orderState is not null")
    Optional<Long> findModernClanIdByOrderCode(@Param("code") String orderCode);

    /**
     * Platform-admin order search. Reads only; never expires or re-writes any
     * counters. Legacy rows (orderState null) remain searchable.
     */
    @Query("select o from SubscriptionOrder o where (:code is null or o.orderCode = :code) "
            + "and (:clan is null or o.clan.id = :clan) and (:buyer is null or o.buyer.id = :buyer) "
            + "and (:state is null or o.orderState = :state) "
            + "and (cast(:fromT as timestamp) is null or o.createdAt >= :fromT) "
            + "and (cast(:toT as timestamp) is null or o.createdAt <= :toT)")
    Page<SubscriptionOrder> searchForAdministration(@Param("code") String code, @Param("clan") Long clanId,
            @Param("buyer") Long buyerId, @Param("state") SubscriptionOrderState state,
            @Param("fromT") LocalDateTime from, @Param("toT") LocalDateTime to, Pageable pageable);
}
