package com.company.project.module.subscription.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class SubscriptionPaymentSettlement {
    private final ClanSubscriptionPeriodRepository periods;

    /** Caller holds clan then order locks and has validated provider evidence. */
    @Transactional(propagation = Propagation.MANDATORY)
    public ClanSubscriptionPeriod apply(SubscriptionOrder order, Clan clan, String transactionNo) {
        if (isRestorationPackage(order)) {
            if (order.getRestorationPeriod() == null) {
                order.setOrderState(SubscriptionOrderState.PAID);
                order.setProviderTransactionNo(transactionNo);
                return null;
            }
            var target = periods.current(clan.getId(), Instant.now())
                    .filter(period -> period.getId().equals(order.getRestorationPeriod().getId()));
            if (target.isEmpty()) {
                return null;
            }
            order.setOrderState(SubscriptionOrderState.PAID);
            order.setProviderTransactionNo(transactionNo);
            return target.get();
        }
        var last = periods.findFirstByClanIdOrderByEndsAtDesc(clan.getId());
        Instant now = Instant.now();
        if (last.isPresent() && last.get().getEndsAt().isAfter(now)
                && !order.getPlanCodeSnapshot().equals(last.get().getOrder().getPlanCodeSnapshot())) {
            return null;
        }
        // The database stores microseconds. Rounding a new start upwards can hide a just-paid period
        // until a coarse system clock advances; existing renewal boundaries must stay exact.
        Instant start = last.map(ClanSubscriptionPeriod::getEndsAt).filter(end -> end.isAfter(now))
                .orElse(now.truncatedTo(ChronoUnit.MICROS));
        Instant end = start.plusSeconds(Math.multiplyExact(order.getDurationDaysSnapshot().longValue(), 86400));
        var period = periods.saveAndFlush(ClanSubscriptionPeriod.builder().clan(clan).order(order)
                .startsAt(start).endsAt(end).build());
        order.setOrderState(SubscriptionOrderState.PAID);
        order.setProviderTransactionNo(transactionNo);
        return period;
    }

    private boolean isRestorationPackage(SubscriptionOrder order) {
        return order.getMaxTreesSnapshot() != null && order.getMaxTreesSnapshot() == 0
                && order.getMaxMembersSnapshot() != null && order.getMaxMembersSnapshot() == 0
                && order.getMaxRetroRestorationsSnapshot() != null && order.getMaxRetroRestorationsSnapshot() > 0;
    }
}
