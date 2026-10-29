package com.company.project.module.subscription.dto.response;

import com.company.project.module.subscription.enums.SubscriptionOrderState;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

public record AdminOrderDetailResponse(Long id, String orderCode, Long clanId, Long buyerId, String planCodeSnapshot,
        String planNameSnapshot, BigDecimal amount, String currency, SubscriptionOrderState storedState,
        SubscriptionOrderState effectiveState, Long version, Integer durationDaysSnapshot, Integer maxTreesSnapshot,
        Integer maxMembersSnapshot, Integer maxRetroRestorationsSnapshot, Long settingsVersion,
        Instant checkoutCreatedAt, Instant paymentExpiresAt, String transactionNo, LocalDateTime createdAt,
        List<AdminOrderPeriodResponse> periods) {
}
