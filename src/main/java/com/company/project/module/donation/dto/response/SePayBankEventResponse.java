package com.company.project.module.donation.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SePayBankEventResponse(Long id, long version, String status, String reason,
        String transactionId, String bankAccountXid, String direction, BigDecimal amount,
        String content, LocalDateTime bankOccurredAt, Long donationId, String reviewReason,
        LocalDateTime processedAt) {
}
