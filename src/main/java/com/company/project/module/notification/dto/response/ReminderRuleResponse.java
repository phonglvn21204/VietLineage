package com.company.project.module.notification.dto.response;

import com.company.project.module.notification.enums.NotificationChannel;

public record ReminderRuleResponse(Long id, Long eventId, String name, Integer triggerBeforeMinutes,
        NotificationChannel channel, Boolean enabled, long version) {
}
