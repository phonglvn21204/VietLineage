package com.company.project.module.subscription.dto.response;

import com.company.project.module.subscription.enums.SubscriptionOrderState;
import java.math.BigDecimal;
import java.time.Instant;

public record SubscriptionOrderResponse(Long id, Long clanId, String orderCode, String planCode,
                                        BigDecimal amount, String currency, SubscriptionOrderState state,
                                        long version, Instant paymentExpiresAt, String paymentUrl, String paymentProvider, SubscriptionTransferResponse transfer) {
}
