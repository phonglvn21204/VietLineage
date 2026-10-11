package com.company.project.module.notification.dto.response;

import com.company.project.module.notification.enums.NotificationStatus;

import java.time.LocalDateTime;

public record EventNotificationResponse(Long id, Long eventId, String title, NotificationStatus status,
        LocalDateTime createdAt) {
}
