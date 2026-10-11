package com.company.project.module.notification.dto.response;

import com.company.project.module.event.enums.EventType;
import com.company.project.module.notification.enums.NotificationChannel;

public record NotificationPreferenceResponse(EventType eventType, NotificationChannel channel, boolean enabled) {
}
