package com.company.project.module.platformadmin.dto.response;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record AdminStatsResponse(LocalDateTime evaluatedAt, Users users, Content content, Subscription subscription,
        Report reports, Revenue revenue, Restoration restorations, List<DailyPoint> dailyStats) {

    public record Users(long total, long active, long inactive, long pending, long banned, long platformAdmins) {
    }

    public record Content(long clans, long familyTrees, long members, long events) {
    }

    public record Subscription(long total, Map<String, Long> ordersByState, long activePeriods) {
    }

    public record Report(long total, Map<String, Long> byStatus) {
    }

    public record Revenue(long totalRevenueVnd, long todayRevenueVnd, long monthRevenueVnd, long paidOrders) {
    }

    public record Restoration(long total, long done, long failed) {
    }

    public record DailyPoint(LocalDate date, long totalUsers, long newUsers, long totalClans, long newClans,
            long dailyRevenueVnd, long totalRevenueVnd, long dailyPaidOrders, long dailyRestorations) {
    }
}
