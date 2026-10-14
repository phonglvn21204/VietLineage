package com.company.project.module.donation.dto.response;

import com.company.project.module.notification.enums.NotificationStatus;
import java.time.LocalDateTime;

public record DonationNoticeResponse(Long id, Long donationId, String kind, String title,
        NotificationStatus status, LocalDateTime createdAt) {
}
