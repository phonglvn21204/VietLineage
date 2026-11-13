package com.company.project.module.platformadmin.service.impl;

import com.company.project.common.security.PlatformAdminAccess;
import com.company.project.module.platformadmin.dto.response.AdminStatsResponse;
import com.company.project.module.platformadmin.service.AdminStatsService;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
// The admin gate holds a user-row lock, which PostgreSQL forbids in read-only transactions.
@Transactional
public class AdminStatsServiceImpl implements AdminStatsService {
    private final PlatformAdminAccess access;
    private final EntityManager em;

    private static final String[] ORDER_STATES = {"PENDING", "PAID", "CANCELLED", "EXPIRED", "PAYMENT_REVIEW"};
    private static final String[] REPORT_STATUSES = {"PENDING", "REVIEWING", "RESOLVED", "REJECTED"};

    @Override
    public AdminStatsResponse overview() {
        access.require();
        Map<String, Long> users = counts(em.createQuery(
                "select u.status, count(u) from User u group by u.status", Object[].class).getResultList());
        long userAdmins = em.createQuery(
                "select count(u) from User u where u.platformRole = :role and u.status = :active", Long.class)
                .setParameter("role", PlatformRole.PLATFORM_ADMIN).setParameter("active", UserStatus.ACTIVE)
                .getSingleResult();
        long clans = em.createQuery("select count(c) from Clan c", Long.class).getSingleResult();
        long trees = em.createQuery("select count(t) from FamilyTree t", Long.class).getSingleResult();
        long members = em.createQuery("select count(m) from FamilyMember m", Long.class).getSingleResult();
        long events = em.createQuery("select count(e) from Event e", Long.class).getSingleResult();
        Map<String, Long> orders = counts(em.createQuery(
                "select o.orderState, count(o) from SubscriptionOrder o group by o.orderState", Object[].class)
                .getResultList());
        Instant now = Instant.now();
        long periods = em.createQuery(
                "select count(p) from ClanSubscriptionPeriod p where p.startsAt <= :now and p.endsAt > :now",
                Long.class).setParameter("now", now).getSingleResult();
        Map<String, Long> reports = counts(em.createQuery(
                "select r.status, count(r) from Report r group by r.status", Object[].class).getResultList());
        return new AdminStatsResponse(LocalDateTime.now(),
                new AdminStatsResponse.Users(total(users), bucket(users.get(UserStatus.ACTIVE.name())),
                        bucket(users.get(UserStatus.INACTIVE.name())), bucket(users.get(UserStatus.PENDING.name())),
                        bucket(users.get(UserStatus.BANNED.name())), userAdmins),
                new AdminStatsResponse.Content(clans, trees, members, events),
                new AdminStatsResponse.Subscription(total(orders), states(orders), periods),
                new AdminStatsResponse.Report(total(reports), statuses(reports)));
    }

    private Map<String, Long> counts(List<Object[]> rows) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (Object[] row : rows) {
            result.put(row[0] == null ? "LEGACY_UNSET" : String.valueOf(row[0]), (Long) row[1]);
        }
        return result;
    }

    private long total(Map<String, Long> counts) {
        return counts.values().stream().mapToLong(Long::longValue).sum();
    }

    private long bucket(Long value) {
        return value == null ? 0 : value;
    }

    private Map<String, Long> states(Map<String, Long> orders) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (String state : ORDER_STATES) {
            result.put(state, bucket(orders.get(state)));
        }
        Long legacy = orders.get("LEGACY_UNSET");
        if (legacy != null) {
            result.put("LEGACY_UNSET", legacy);
        }
        return result;
    }

    private Map<String, Long> statuses(Map<String, Long> reports) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (String status : REPORT_STATUSES) {
            result.put(status, bucket(reports.get(status)));
        }
        return result;
    }
}
