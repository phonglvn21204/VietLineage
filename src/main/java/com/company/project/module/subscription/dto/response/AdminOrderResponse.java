package com.company.project.module.subscription.dto.response;

import com.company.project.module.subscription.enums.SubscriptionOrderState;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Admin observation row. `storedState` is the committed order state,
 * `effectiveState` resolves an expired PENDING without writing to the DB.
 * Buyer identity is an id only: no email, phone or payment URL is exposed.
 */
public record AdminOrderResponse(Long id, String orderCode, Long clanId, Long buyerId, String planCodeSnapshot,
        BigDecimal amount, String currency, SubscriptionOrderState storedState,
        SubscriptionOrderState effectiveState, Long version, Instant paymentExpiresAt, LocalDateTime createdAt) {
}
