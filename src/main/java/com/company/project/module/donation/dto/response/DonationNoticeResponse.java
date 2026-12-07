package com.company.project.module.donation.dto.response;

import com.company.project.module.notification.enums.NotificationStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DonationNoticeResponse(Long id, Long donationId, String kind, String title,
        NotificationStatus status, LocalDateTime createdAt, Long clanId, Long campaignId,
        Long refundRequestId, Long issueId) {
}
