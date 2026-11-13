package com.company.project.module.subscription.repository;

import com.company.project.module.subscription.entity.SubscriptionPaymentEvent;
import com.company.project.module.subscription.enums.PaymentEventResult;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubscriptionPaymentEventRepository extends JpaRepository<SubscriptionPaymentEvent, Long> {
    boolean existsByEventDigest(String digest);

    /**
     * Platform-admin receipt review, mainly for result=REVIEW lookups. A
     * REVIEW event can also exist for an order that is already PAID.
     */
    @Query("select e from SubscriptionPaymentEvent e where (:result is null or e.result = :result) "
            + "and (:order is null or e.order.id = :order) "
            + "and (cast(:fromT as timestamp) is null or e.createdAt >= :fromT) "
            + "and (cast(:toT as timestamp) is null or e.createdAt <= :toT)")
    Page<SubscriptionPaymentEvent> searchForAdministration(@Param("result") PaymentEventResult result,
            @Param("order") Long orderId, @Param("fromT") LocalDateTime from, @Param("toT") LocalDateTime to,
            Pageable pageable);
}
