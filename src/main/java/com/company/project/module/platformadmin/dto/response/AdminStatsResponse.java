package com.company.project.module.platformadmin.dto.response;

import java.time.LocalDateTime;
import java.util.Map;

public record AdminStatsResponse(LocalDateTime evaluatedAt, Users users, Content content, Subscription subscription,
        Report reports) {

    public record Users(long total, long active, long inactive, long pending, long banned, long platformAdmins) {
    }

    public record Content(long clans, long familyTrees, long members, long events) {
    }

    public record Subscription(long total, Map<String, Long> ordersByState, long activePeriods) {
    }

    public record Report(long total, Map<String, Long> byStatus) {
    }
}
