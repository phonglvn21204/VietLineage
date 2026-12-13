package com.company.project.module.subscription.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SubscriptionSettlementDecisionTest {
    private final ClanSubscriptionPeriodRepository periods = mock(ClanSubscriptionPeriodRepository.class);
    private final SubscriptionPaymentSettlement settlement = new SubscriptionPaymentSettlement(periods);
    private final Clan clan = Clan.builder().id(7L).build();

    @Test
    void standaloneRestorationPackagePaysWithoutCreatingClanPeriod() {
        SubscriptionOrder order = packageOrder();
        assertThat(settlement.apply(order, clan, "SEPAY:1")).isNull();
        assertThat(order.getOrderState()).isEqualTo(SubscriptionOrderState.PAID);
        assertThat(order.getProviderTransactionNo()).isEqualTo("SEPAY:1");
        verify(periods, never()).saveAndFlush(any());
    }

    @Test
    void attachedRestorationPackageOnlyPaysItsCurrentPeriod() {
        ClanSubscriptionPeriod attached = ClanSubscriptionPeriod.builder().id(11L).build();
        SubscriptionOrder order = packageOrder();
        order.setRestorationPeriod(attached);
        assertThat(settlement.apply(order, clan, "SEPAY:2")).isNull();
        assertThat(order.getOrderState()).isEqualTo(SubscriptionOrderState.PENDING);
        when(periods.current(org.mockito.ArgumentMatchers.eq(7L), any(Instant.class)))
                .thenReturn(Optional.of(ClanSubscriptionPeriod.builder().id(12L).build()));
        assertThat(settlement.apply(order, clan, "SEPAY:2")).isNull();
        assertThat(order.getOrderState()).isEqualTo(SubscriptionOrderState.PENDING);
        when(periods.current(org.mockito.ArgumentMatchers.eq(7L), any(Instant.class)))
                .thenReturn(Optional.of(attached));
        assertThat(settlement.apply(order, clan, "SEPAY:2")).isSameAs(attached);
        assertThat(order.getOrderState()).isEqualTo(SubscriptionOrderState.PAID);
    }

    @Test
    void activeDifferentPlanBlocksRenewalButSamePlanExtendsPaidThroughDate() {
        Instant existingEnd = Instant.now().plusSeconds(86400);
        SubscriptionOrder previousOrder = normalOrder("PRO");
        ClanSubscriptionPeriod previous = ClanSubscriptionPeriod.builder()
                .order(previousOrder).endsAt(existingEnd).build();
        when(periods.findFirstByClanIdOrderByEndsAtDesc(7L)).thenReturn(Optional.of(previous));
        SubscriptionOrder different = normalOrder("BASIC");
        assertThat(settlement.apply(different, clan, "SEPAY:3")).isNull();
        assertThat(different.getOrderState()).isEqualTo(SubscriptionOrderState.PENDING);
        when(periods.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        SubscriptionOrder matching = normalOrder("PRO");
        var extended = settlement.apply(matching, clan, "SEPAY:4");
        assertThat(extended.getStartsAt()).isEqualTo(existingEnd);
        assertThat(matching.getOrderState()).isEqualTo(SubscriptionOrderState.PAID);
    }

    private SubscriptionOrder packageOrder() {
        return SubscriptionOrder.builder().maxTreesSnapshot(0).maxMembersSnapshot(0)
                .maxRetroRestorationsSnapshot(2).orderState(SubscriptionOrderState.PENDING).build();
    }

    private SubscriptionOrder normalOrder(String plan) {
        return SubscriptionOrder.builder().planCodeSnapshot(plan).durationDaysSnapshot(30)
                .maxTreesSnapshot(2).maxMembersSnapshot(100).maxRetroRestorationsSnapshot(0)
                .orderState(SubscriptionOrderState.PENDING).build();
    }
}
