package com.company.project.module.notification.dto.response;

import java.time.Instant;

public record EventAnnouncementResponse(Long notificationRuleId, Long eventId, String idempotencyKey,
        long eventVersion, Instant queuedAt) {}
