package com.company.project.module.clan.dto.response;

import com.company.project.module.notification.enums.NotificationStatus;
import java.time.LocalDateTime;

public record SuccessionNoticeResponse(Long id, Long clanId, String referenceType, Long referenceId,
        String title, NotificationStatus status, LocalDateTime createdAt) {}
