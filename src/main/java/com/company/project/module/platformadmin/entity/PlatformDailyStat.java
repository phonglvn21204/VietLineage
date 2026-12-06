package com.company.project.module.platformadmin.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "platform_daily_stats")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlatformDailyStat {
    @Id
    @Column(name = "stat_date", nullable = false)
    private LocalDate statDate;

    private long totalUsers;
    private long newUsers;
    private long totalClans;
    private long newClans;
    private long totalTrees;
    private long totalMembers;
    private long paidOrders;
    private long dailyPaidOrders;
    private long totalRevenueVnd;
    private long dailyRevenueVnd;
    private long activeSubscriptions;
    private long totalRestorations;
    private long dailyRestorations;
    private Instant computedAt;
}
