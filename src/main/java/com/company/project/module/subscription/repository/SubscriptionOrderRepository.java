package com.company.project.module.subscription.repository;

import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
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
    Page<SubscriptionOrder> findByBuyerIdAndOrderStateIsNotNull(Long buyerId, Pageable pageable);
    Optional<SubscriptionOrder> findByOrderCode(String orderCode);
    boolean existsByProviderTransactionNo(String transactionNo);

    @Query("select o.clan.id from SubscriptionOrder o where o.orderCode = :code and o.orderState is not null")
    Optional<Long> findModernClanIdByOrderCode(@Param("code") String orderCode);
}
