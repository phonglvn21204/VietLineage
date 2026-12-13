package com.company.project.module.restoration.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RestorationQuotaReaderDecisionTest {
    private final ClanSubscriptionPeriodRepository periods = mock(ClanSubscriptionPeriodRepository.class);
    private final RestorationRequestRepository requests = mock(RestorationRequestRepository.class);
    private final SubscriptionOrderRepository orders = mock(SubscriptionOrderRepository.class);
    private final RestorationQuotaReader reader = new RestorationQuotaReader(periods, requests, orders);

    @Test
    void standaloneCreditsAndUsageAreReturnedWithoutAnActivePeriod() {
        when(periods.current(eq(2L), any(Instant.class))).thenReturn(Optional.empty());
        when(orders.sumStandaloneRestorationCredits(2L, SubscriptionOrderState.PAID)).thenReturn(7L);
        when(requests.countByClanIdAndSubscriptionPeriodIdIsNullAndQuotaState(2L, RestorationQuotaState.RESERVED)).thenReturn(2L);
        when(requests.countByClanIdAndSubscriptionPeriodIdIsNullAndQuotaState(2L, RestorationQuotaState.CONSUMED)).thenReturn(3L);

        var usage = reader.read(2L, null);
        assertThat(usage.periodId()).isNull();
        assertThat(usage.limit()).isEqualTo(7);
        assertThat(usage.consumed()).isEqualTo(3);
        assertThat(usage.reserved()).isEqualTo(2);
        assertThat(usage.remaining()).isEqualTo(2);
    }

    @Test
    void absentStandaloneCreditsAndOverusedQuotaClampRemainingToZero() {
        when(periods.current(eq(2L), any(Instant.class))).thenReturn(Optional.empty());
        when(requests.countByClanIdAndSubscriptionPeriodIdIsNullAndQuotaState(2L, RestorationQuotaState.CONSUMED)).thenReturn(1L);
        assertThat(reader.read(2L, null).remaining()).isZero();
    }

    @Test
    void explicitPeriodMustBelongToTheRequestedClan() {
        when(periods.findById(4L)).thenReturn(Optional.of(period(9L, 3)));
        assertThatThrownBy(() -> reader.read(2L, 4L)).isInstanceOf(RestorationException.class);
        verifyNoInteractions(requests, orders);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {-1, 1000001})
    void invalidPlanSnapshotsCannotCreateUsableQuota(Integer baseLimit) {
        when(periods.findById(4L)).thenReturn(Optional.of(period(2L, baseLimit)));
        assertThatThrownBy(() -> reader.read(2L, 4L)).isInstanceOf(RestorationException.class);
    }

    @Test
    void explicitPeriodAggregatesOnlyItsOwnCreditsAndUsage() {
        when(periods.findById(4L)).thenReturn(Optional.of(period(2L, 5)));
        when(orders.sumRestorationCredits(4L, SubscriptionOrderState.PAID)).thenReturn(3L);
        when(requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(2L, 4L, RestorationQuotaState.RESERVED)).thenReturn(2L);
        when(requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(2L, 4L, RestorationQuotaState.CONSUMED)).thenReturn(1L);

        var usage = reader.read(2L, 4L);
        assertThat(usage.periodId()).isEqualTo(4L);
        assertThat(usage.limit()).isEqualTo(8);
        assertThat(usage.remaining()).isEqualTo(5);
        assertThat(usage.startsAt()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void currentPeriodIncludesStandaloneCreditsAndNullAddonAsZero() {
        when(periods.current(eq(2L), any(Instant.class))).thenReturn(Optional.of(period(2L, 5)));
        when(orders.sumStandaloneRestorationCredits(2L, SubscriptionOrderState.PAID)).thenReturn(2L);
        when(requests.countByClanIdAndSubscriptionPeriodIdIsNullAndQuotaState(2L, RestorationQuotaState.RESERVED)).thenReturn(1L);
        when(requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(2L, 4L, RestorationQuotaState.CONSUMED)).thenReturn(2L);

        var usage = reader.read(2L, null);
        assertThat(usage.periodId()).isEqualTo(4L);
        assertThat(usage.limit()).isEqualTo(7);
        assertThat(usage.reserved()).isEqualTo(1L);
        assertThat(usage.consumed()).isEqualTo(2L);
        assertThat(usage.remaining()).isEqualTo(4L);
    }

    @Test
    void purchasedCreditsCannotRaiseTotalPastSupportedLimit() {
        when(periods.findById(4L)).thenReturn(Optional.of(period(2L, 1000000)));
        when(orders.sumRestorationCredits(4L, SubscriptionOrderState.PAID)).thenReturn(1L);
        assertThatThrownBy(() -> reader.read(2L, 4L)).isInstanceOf(RestorationException.class);
    }

    @Test
    void admissionReturnsPeriodOnlyWhileCreditsRemain() {
        when(periods.current(eq(2L), any(Instant.class))).thenReturn(Optional.of(period(2L, 2)));
        when(requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(2L, 4L, RestorationQuotaState.RESERVED)).thenReturn(1L);
        assertThat(reader.admissionPeriodId(2L)).isEqualTo(4L);

        when(requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(2L, 4L, RestorationQuotaState.CONSUMED)).thenReturn(1L);
        assertThat(reader.admissionPeriodId(2L)).isNull();
    }

    @Test
    void admissionWithoutPeriodReturnsNoPeriodId() {
        when(periods.current(eq(2L), any(Instant.class))).thenReturn(Optional.empty());
        assertThat(reader.admissionPeriodId(2L)).isNull();
        verifyNoInteractions(requests, orders);
    }

    private ClanSubscriptionPeriod period(Long clanId, Integer baseLimit) {
        return ClanSubscriptionPeriod.builder().id(4L).clan(Clan.builder().id(clanId).build())
                .order(SubscriptionOrder.builder().maxRetroRestorationsSnapshot(baseLimit).build())
                .startsAt(Instant.parse("2026-01-01T00:00:00Z"))
                .endsAt(Instant.parse("2027-01-01T00:00:00Z")).build();
    }
}
