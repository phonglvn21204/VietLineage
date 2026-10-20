package com.company.project.module.donation.dto.response;

import java.math.BigDecimal;

public record DonationSummaryResponse(BigDecimal originalReceived, BigDecimal completedRefund,
        BigDecimal refundReserved, BigDecimal allocationOut, BigDecimal allocationIn,
        BigDecimal netRecordedReceived, BigDecimal purposeRecordedAmount, String basis) {
}
