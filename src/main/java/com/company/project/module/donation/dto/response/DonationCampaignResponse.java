package com.company.project.module.donation.dto.response;

import com.company.project.module.donation.enums.DonationCampaignStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record DonationCampaignResponse(Long id, Long clanId, long version, DonationCampaignStatus status,
        String name, String purpose, String cancellationRules, String supportContact, String currency,
        BigDecimal targetAmount, Long eventId, Long fundAccountVersionId, Long fundAccountVersion,
        LocalDateTime opensAt, LocalDateTime closesAt, LocalDateTime openedAt,
        LocalDateTime closedAt, LocalDateTime cancelledAt, String cancelReason,
        Long financePlanId, Integer financeBudgetRevision) {
}
