package com.company.project.module.restoration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.restoration.support.RestorationQuotaReader;
import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RestorationQuotaReaderDecisionBoundaryTest {
    private final ClanSubscriptionPeriodRepository periods = mock(ClanSubscriptionPeriodRepository.class);
    private final RestorationRequestRepository requests = mock(RestorationRequestRepository.class);
    private final SubscriptionOrderRepository orders = mock(SubscriptionOrderRepository.class);
    private final RestorationQuotaReader reader = new RestorationQuotaReader(periods, requests, orders);

    @Test
    void currentReadWithoutPeriodUsesStandaloneCreditsAndClampsRemainingAtZero() {
        when(periods.current(org.mockito.ArgumentMatchers.eq(7L), any(Instant.class))).thenReturn(Optional.empty());
        when(orders.sumStandaloneRestorationCredits(7L, SubscriptionOrderState.PAID)).thenReturn(3L);
        when(requests.countByClanIdAndSubscriptionPeriodIdIsNullAndQuotaState(7L, RestorationQuotaState.RESERVED))
                .thenReturn(2L);
        when(requests.countByClanIdAndSubscriptionPeriodIdIsNullAndQuotaState(7L, RestorationQuotaState.CONSUMED))
                .thenReturn(2L);

        var usage = reader.read(7L, null);

        assertThat(usage.periodId()).isNull();
        assertThat(usage.limit()).isEqualTo(3);
        assertThat(usage.consumed()).isEqualTo(2);
        assertThat(usage.reserved()).isEqualTo(2);
        assertThat(usage.remaining()).isZero();
    }

    @Test
    void nullStandaloneCreditAggregateBecomesZero() {
        when(periods.current(org.mockito.ArgumentMatchers.eq(7L), any(Instant.class))).thenReturn(Optional.empty());
        when(orders.sumStandaloneRestorationCredits(7L, SubscriptionOrderState.PAID)).thenReturn(null);

        assertThat(reader.read(7L, null).limit()).isZero();
    }

    @Test
    void explicitPeriodMustExistAndBelongToClan() {
        when(periods.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> reader.read(7L, 9L)).isInstanceOf(RestorationException.class);

        Clan other = mock(Clan.class);
        when(other.getId()).thenReturn(8L);
        ClanSubscriptionPeriod period = mock(ClanSubscriptionPeriod.class);
        when(period.getClan()).thenReturn(other);
        when(periods.findById(9L)).thenReturn(Optional.of(period));
        assertThatThrownBy(() -> reader.read(7L, 9L)).isInstanceOf(RestorationException.class);
    }

    @Test
    void explicitPeriodRejectsInvalidBaseLimits() {
        assertInvalidBaseLimit(null);
        assertInvalidBaseLimit(-1);
        assertInvalidBaseLimit(1_000_001);
    }

    @Test
    void periodReadAddsBaseAddonAndStandaloneUsageOnlyForCurrentLookup() {
        ClanSubscriptionPeriod period = period(9L, 5);
        when(periods.current(org.mockito.ArgumentMatchers.eq(7L), any(Instant.class))).thenReturn(Optional.of(period));
        when(orders.sumStandaloneRestorationCredits(7L, SubscriptionOrderState.PAID)).thenReturn(2L);
        when(orders.sumRestorationCredits(9L, SubscriptionOrderState.PAID)).thenReturn(3L);
        when(requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(7L, 9L, RestorationQuotaState.RESERVED))
                .thenReturn(1L);
        when(requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(7L, 9L, RestorationQuotaState.CONSUMED))
                .thenReturn(2L);
        when(requests.countByClanIdAndSubscriptionPeriodIdIsNullAndQuotaState(7L, RestorationQuotaState.RESERVED))
                .thenReturn(1L);
        when(requests.countByClanIdAndSubscriptionPeriodIdIsNullAndQuotaState(7L, RestorationQuotaState.CONSUMED))
                .thenReturn(1L);

        var usage = reader.read(7L, null);

        assertThat(usage.periodId()).isEqualTo(9L);
        assertThat(usage.limit()).isEqualTo(10);
        assertThat(usage.consumed()).isEqualTo(3);
        assertThat(usage.reserved()).isEqualTo(2);
        assertThat(usage.remaining()).isEqualTo(5);
    }

    @Test
    void nullAddonAggregateBecomesZero() {
        ClanSubscriptionPeriod period = period(9L, 5);
        when(periods.findById(9L)).thenReturn(Optional.of(period));
        when(orders.sumRestorationCredits(9L, SubscriptionOrderState.PAID)).thenReturn(null);

        assertThat(reader.read(7L, 9L).limit()).isEqualTo(5);
    }

    @Test
    void admissionReturnsNullWithoutPeriodOrWhenQuotaIsFullAndIdWhenSpaceRemains() {
        when(periods.current(org.mockito.ArgumentMatchers.eq(7L), any(Instant.class))).thenReturn(Optional.empty());
        assertThat(reader.admissionPeriodId(7L)).isNull();

        ClanSubscriptionPeriod period = period(9L, 2);
        when(periods.current(org.mockito.ArgumentMatchers.eq(7L), any(Instant.class))).thenReturn(Optional.of(period));
        when(orders.sumRestorationCredits(9L, SubscriptionOrderState.PAID)).thenReturn(1L);
        when(requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(7L, 9L, RestorationQuotaState.RESERVED))
                .thenReturn(1L);
        when(requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(7L, 9L, RestorationQuotaState.CONSUMED))
                .thenReturn(2L);
        assertThat(reader.admissionPeriodId(7L)).isNull();

        when(requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(7L, 9L, RestorationQuotaState.CONSUMED))
                .thenReturn(1L);
        assertThat(reader.admissionPeriodId(7L)).isEqualTo(9L);
    }

    private void assertInvalidBaseLimit(Integer limit) {
        ClanSubscriptionPeriod period = period(9L, limit);
        when(periods.findById(9L)).thenReturn(Optional.of(period));
        assertThatThrownBy(() -> reader.read(7L, 9L)).isInstanceOf(RestorationException.class);
    }

    private ClanSubscriptionPeriod period(Long id, Integer baseLimit) {
        Clan clan = mock(Clan.class);
        when(clan.getId()).thenReturn(7L);
        SubscriptionOrder order = mock(SubscriptionOrder.class);
        when(order.getMaxRetroRestorationsSnapshot()).thenReturn(baseLimit);
        ClanSubscriptionPeriod period = mock(ClanSubscriptionPeriod.class);
        when(period.getId()).thenReturn(id);
        when(period.getClan()).thenReturn(clan);
        when(period.getOrder()).thenReturn(order);
        when(period.getStartsAt()).thenReturn(Instant.parse("2026-01-01T00:00:00Z"));
        when(period.getEndsAt()).thenReturn(Instant.parse("2027-01-01T00:00:00Z"));
        return period;
    }
}
