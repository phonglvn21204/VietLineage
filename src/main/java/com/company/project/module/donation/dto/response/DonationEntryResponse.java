package com.company.project.module.donation.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record DonationEntryResponse(Long id, String kind, long resultVersion, boolean selfReviewed,
        BigDecimal amount, BigDecimal previousAmount, Long refundRequestId, Long targetCampaignId,
        String issueState, Long parentEntryId, String reason, LocalDateTime recordedAt,
        Long actorId, String actorName, String source) {
}
