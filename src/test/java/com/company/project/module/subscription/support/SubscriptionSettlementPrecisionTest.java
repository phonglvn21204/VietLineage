package com.company.project.module.subscription.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class SubscriptionSettlementPrecisionTest {
    private final ClanSubscriptionPeriodRepository periods = mock(ClanSubscriptionPeriodRepository.class);
    private final SubscriptionPaymentSettlement settlement = new SubscriptionPaymentSettlement(periods);
    private final Clan clan = Clan.builder().id(10L).build();

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-01T00:00:00.123456100Z", "2026-12-01T00:00:00.123456500Z", "2026-12-01T00:00:00.123456900Z",
            "2026-12-01T00:00:00.123456000Z", "2026-12-01T00:00:00.999999900Z"})
    void aNewPaidPeriodCannotRoundIntoTheFutureAtDatabaseMicrosecondPrecision(String timestamp) {
        Instant now = Instant.parse(timestamp);
        var order = order();
        when(periods.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        try (MockedStatic<Instant> clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            clock.when(Instant::now).thenReturn(now);
            var result = settlement.apply(order, clan, "SYNTHETIC_PAYMENT");
            assertThat(result.getStartsAt()).isEqualTo(now.truncatedTo(ChronoUnit.MICROS)).isBeforeOrEqualTo(now);
            assertThat(result.getEndsAt()).isEqualTo(result.getStartsAt().plusSeconds(30L * 86400));
            assertThat(order.getOrderState()).isEqualTo(SubscriptionOrderState.PAID);
        }
    }

    @Test
    void renewalPreservesTheExistingPaidThroughInstantExactly() {
        Instant now = Instant.parse("2026-12-01T00:00:00.123456900Z");
        Instant paidThrough = Instant.parse("2026-12-10T01:02:03.987654Z");
        var previous = ClanSubscriptionPeriod.builder().order(order()).endsAt(paidThrough).build();
        when(periods.findFirstByClanIdOrderByEndsAtDesc(10L)).thenReturn(Optional.of(previous));
        when(periods.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        try (MockedStatic<Instant> clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            clock.when(Instant::now).thenReturn(now);
            assertThat(settlement.apply(order(), clan, "SYNTHETIC_RENEWAL").getStartsAt()).isEqualTo(paidThrough);
        }
    }

    @Test
    void aLapsedPeriodRestartsAtTheCurrentDatabasePrecisionWithoutFillingTheGap() {
        Instant now = Instant.parse("2026-12-01T00:00:00.123456900Z");
        when(periods.findFirstByClanIdOrderByEndsAtDesc(10L)).thenReturn(Optional.of(ClanSubscriptionPeriod.builder()
                .order(order()).endsAt(now.minusSeconds(86400)).build()));
        when(periods.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        try (MockedStatic<Instant> clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            clock.when(Instant::now).thenReturn(now);
            assertThat(settlement.apply(order(), clan, "SYNTHETIC_RESTART").getStartsAt()).isEqualTo(now.truncatedTo(ChronoUnit.MICROS));
        }
    }

    private SubscriptionOrder order() {
        return SubscriptionOrder.builder().planCodeSnapshot("SYNTHETIC").durationDaysSnapshot(30)
                .maxTreesSnapshot(2).maxMembersSnapshot(100).maxRetroRestorationsSnapshot(0)
                .orderState(SubscriptionOrderState.PENDING).build();
    }
}
