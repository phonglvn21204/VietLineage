package com.company.project.module.subscription.dto.response;

import com.company.project.module.subscription.enums.PaymentEventResult;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Verbatim gateway receipt metadata; never includes the signed callback URL. */
public record AdminPaymentEventResponse(Long id, Long orderId, PaymentEventResult result, BigDecimal amount,
        String responseCode, String transactionStatus, String reviewReason, LocalDateTime createdAt) {
}
