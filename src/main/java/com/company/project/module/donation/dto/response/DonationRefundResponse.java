package com.company.project.module.donation.dto.response;

import java.math.BigDecimal;

public record DonationRefundResponse(Long id, long version, String status, BigDecimal requestedAmount,
        BigDecimal approvedAmount, BigDecimal completedAmount, BigDecimal releasedAmount, BigDecimal outstandingAmount) {
}
