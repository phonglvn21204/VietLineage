package com.company.project.module.donation.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record DonationResponse(Long id, Long clanId, Long campaignId, long version, String origin, String status,
        BigDecimal declaredAmount, BigDecimal confirmedAmount, BigDecimal refundedAmount,
        BigDecimal reservedRefundAmount, BigDecimal allocatedAmount, String refundState,
        boolean refundDue, LocalDateTime createdAt, Long donorId, String donorName, String paymentMethod) {
}
