package com.company.project.module.platformadmin.support;

import com.company.project.module.platformadmin.entity.PlatformDailyStat;
import com.company.project.module.platformadmin.repository.PlatformDailyStatRepository;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Component
@RequiredArgsConstructor
@Slf4j
public class PlatformDailyStatsJob {
    public static final ZoneId STATS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final EntityManager em;
    private final PlatformDailyStatRepository repository;

    @Scheduled(cron = "${app.platform.stats.daily-cron:0 5 0 * * *}", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void runDailySnapshot() {
        LocalDate today = LocalDate.now(STATS_ZONE);
        captureForDate(today.minusDays(1));
        captureForDate(today);
        log.info("Platform daily stats snapshot completed for {}", today);
    }

    @Transactional
    public void ensureRecentHistory(int days) {
        LocalDate today = LocalDate.now(STATS_ZONE);
        for (int i = days - 1; i >= 1; i--) {
            LocalDate date = today.minusDays(i);
            if (!repository.existsById(date)) {
                captureForDate(date);
            }
        }
        captureForDate(today);
    }

    @Transactional
    public PlatformDailyStat captureForDate(LocalDate date) {
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();
        Instant dayStartInstant = dayStart.atZone(STATS_ZONE).toInstant();
        Instant dayEndInstant = dayEnd.atZone(STATS_ZONE).toInstant();

        long totalUsers = count("select count(u) from User u where u.createdAt < :end", dayEnd);
        long newUsers = countRange("select count(u) from User u where u.createdAt >= :start and u.createdAt < :end",
                dayStart, dayEnd);
        long totalClans = count("select count(c) from Clan c where c.createdAt < :end", dayEnd);
        long newClans = countRange("select count(c) from Clan c where c.createdAt >= :start and c.createdAt < :end",
                dayStart, dayEnd);
        long totalTrees = count("select count(t) from FamilyTree t where t.createdAt < :end", dayEnd);
        long totalMembers = count("select count(m) from FamilyMember m where m.createdAt < :end", dayEnd);

        long paidOrders = em.createQuery(
                "select count(o) from SubscriptionOrder o where o.orderState = :paid and o.createdAt < :end",
                Long.class)
                .setParameter("paid", SubscriptionOrderState.PAID)
                .setParameter("end", dayEnd)
                .getSingleResult();
        long dailyPaidOrders = em.createQuery(
                "select count(o) from SubscriptionOrder o where o.orderState = :paid and o.createdAt >= :start and o.createdAt < :end",
                Long.class)
                .setParameter("paid", SubscriptionOrderState.PAID)
                .setParameter("start", dayStart)
                .setParameter("end", dayEnd)
                .getSingleResult();
        long totalRevenueVnd = sumAmount(
                "select coalesce(sum(o.amount), 0) from SubscriptionOrder o where o.orderState = :paid and o.createdAt < :end",
                null, dayEnd);
        long dailyRevenueVnd = sumAmount(
                "select coalesce(sum(o.amount), 0) from SubscriptionOrder o where o.orderState = :paid and o.createdAt >= :start and o.createdAt < :end",
                dayStart, dayEnd);

        long activeSubscriptions = em.createQuery(
                "select count(p) from ClanSubscriptionPeriod p where p.startsAt <= :end and p.endsAt > :start",
                Long.class)
                .setParameter("start", dayStartInstant)
                .setParameter("end", dayEndInstant)
                .getSingleResult();

        long totalRestorations = em.createQuery(
                "select count(r) from RestorationRequest r where r.queuedAt < :end", Long.class)
                .setParameter("end", dayEndInstant)
                .getSingleResult();
        long dailyRestorations = em.createQuery(
                "select count(r) from RestorationRequest r where r.queuedAt >= :start and r.queuedAt < :end",
                Long.class)
                .setParameter("start", dayStartInstant)
                .setParameter("end", dayEndInstant)
                .getSingleResult();

        PlatformDailyStat row = repository.findById(date)
                .orElseGet(() -> PlatformDailyStat.builder().statDate(date).build());
        row.setTotalUsers(totalUsers);
        row.setNewUsers(newUsers);
        row.setTotalClans(totalClans);
        row.setNewClans(newClans);
        row.setTotalTrees(totalTrees);
        row.setTotalMembers(totalMembers);
        row.setPaidOrders(paidOrders);
        row.setDailyPaidOrders(dailyPaidOrders);
        row.setTotalRevenueVnd(totalRevenueVnd);
        row.setDailyRevenueVnd(dailyRevenueVnd);
        row.setActiveSubscriptions(activeSubscriptions);
        row.setTotalRestorations(totalRestorations);
        row.setDailyRestorations(dailyRestorations);
        row.setComputedAt(Instant.now());
        return repository.save(row);
    }

    private long count(String jpql, LocalDateTime end) {
        return em.createQuery(jpql, Long.class).setParameter("end", end).getSingleResult();
    }

    private long countRange(String jpql, LocalDateTime start, LocalDateTime end) {
        return em.createQuery(jpql, Long.class)
                .setParameter("start", start)
                .setParameter("end", end)
                .getSingleResult();
    }

    private long sumAmount(String jpql, LocalDateTime start, LocalDateTime end) {
        var query = em.createQuery(jpql, BigDecimal.class)
                .setParameter("paid", SubscriptionOrderState.PAID)
                .setParameter("end", end);
        if (start != null) {
            query.setParameter("start", start);
        }
        BigDecimal value = query.getSingleResult();
        return value == null ? 0L : value.longValue();
    }
}
