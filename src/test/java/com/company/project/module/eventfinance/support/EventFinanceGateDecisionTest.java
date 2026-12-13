package com.company.project.module.eventfinance.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.event.entity.Event;
import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;
import com.company.project.module.eventfinance.entity.EventFinancePlan;
import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.company.project.module.eventfinance.repository.EventFinancePlanRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventFinanceGateDecisionTest {
    private final EventFinancePlanRepository plans = mock(EventFinancePlanRepository.class);
    private final EventFinanceTotals totals = mock(EventFinanceTotals.class);
    private final SePayBankHubProperties bank = mock(SePayBankHubProperties.class);
    private final EntityManager em = mock(EntityManager.class);
    private final EventFinanceGate gate = new EventFinanceGate(plans, totals, bank, em);
    private final LocalDateTime future = LocalDateTime.now().plusDays(10);
    private DonationCampaign campaign;
    private EventFinancePlan plan;

    @BeforeEach
    void setup() {
        Clan clan = new Clan();
        clan.setId(2L);
        Event event = new Event();
        event.setId(3L);
        event.setEndTime(future);
        campaign = DonationCampaign.builder().id(4L).clan(clan).event(event).closesAt(future.plusDays(1)).build();
        plan = EventFinancePlan.builder().id(5L).event(event).clan(clan).state("APPROVED")
                .environment("LIVE").budgetTotal(BigDecimal.valueOf(100)).budgetRevision(7).build();
        when(plans.findByEventIdAndClanId(3L, 2L)).thenReturn(Optional.of(plan));
        when(bank.getEnvironment()).thenReturn("LIVE");
    }

    @Test
    void openingRequiresAnApprovedCompatiblePlanAndCopiesItsBudgetRevision() {
        gate.beforeOpen(campaign);
        assertThat(campaign.getFinancePlanId()).isEqualTo(5L);
        assertThat(campaign.getFinanceBudgetRevision()).isEqualTo(7);
        assertThat(campaign.getTargetAmount()).isEqualByComparingTo("100");
        assertThat(plan.getState()).isEqualTo("FUNDRAISING");

        plan.setState("APPROVED");
        campaign.setTargetAmount(BigDecimal.valueOf(50));
        gate.beforeOpen(campaign);
        assertThat(campaign.getTargetAmount()).isEqualByComparingTo("50");

        plan.setState("DRAFT");
        assertRejected(() -> gate.beforeOpen(campaign));
        plan.setState("APPROVED");
        campaign.setTargetAmount(BigDecimal.valueOf(101));
        assertRejected(() -> gate.beforeOpen(campaign));
        campaign.setTargetAmount(BigDecimal.valueOf(50));
        when(bank.isEnabled()).thenReturn(true);
        when(bank.getEnvironment()).thenReturn("SANDBOX");
        assertRejected(() -> gate.beforeOpen(campaign));
        when(bank.getEnvironment()).thenReturn("LIVE");
        gate.beforeOpen(campaign);
    }

    @Test
    void openingWithoutPlanRespectsEventPolicyAndCollectionDeadline() {
        when(plans.findByEventIdAndClanId(3L, 2L)).thenReturn(Optional.empty());
        campaign.getEvent().setFinancePlanRequired(false);
        gate.beforeOpen(campaign);
        campaign.getEvent().setFinancePlanRequired(true);
        assertRejected(() -> gate.beforeOpen(campaign));
        campaign.setClosesAt(LocalDateTime.now().minusDays(1));
        assertRejected(() -> gate.beforeOpen(campaign));
        campaign.setEvent(null);
        campaign.setClosesAt(null);
        gate.beforeOpen(campaign);
    }

    @Test
    void contributionsAndReceiptsUseCurrentEventScopeAndEarliestDeadline() {
        plan.setState("FUNDRAISING");
        assertThat(gate.contribution(campaign, "LIVE")).isEqualTo(future);
        verify(em).refresh(any(Event.class), any(LockModeType.class));
        plan.setState("CLOSED");
        assertRejected(() -> gate.contribution(campaign, "LIVE"));
        plan.setState("FUNDRAISING");
        assertRejected(() -> gate.contribution(campaign, "SANDBOX"));
        campaign.setAutoClosedCutoff(future.minusDays(1));
        assertThat(gate.receiptCutoff(campaign)).isEqualTo(future.minusDays(1));
        campaign.setAutoClosedCutoff(null);
        assertThat(gate.receiptCutoff(campaign)).isEqualTo(future);
        campaign.setClosesAt(LocalDateTime.now().minusDays(1));
        assertRejected(() -> gate.contribution(campaign, "LIVE"));
        campaign.setEvent(null);
        campaign.setClosesAt(null);
        assertThat(gate.contribution(campaign, "LIVE")).isNull();
        assertThat(gate.receiptCutoff(campaign)).isNull();
    }

    @Test
    void settlementAndMutationAreScopedToTheEventPlan() {
        Donation donation = Donation.builder().campaign(campaign).build();
        assertThat(gate.settled(campaign)).isFalse();
        gate.mutable(donation);
        plan.setState("SETTLED");
        assertThat(gate.settled(campaign)).isTrue();
        assertRejected(() -> gate.mutable(donation));
        when(plans.findByEventIdAndClanId(3L, 2L)).thenReturn(Optional.empty());
        assertThat(gate.settled(campaign)).isFalse();
        gate.mutable(donation);
    }

    @Test
    void bankReservationAndDispositionCheckAvailableFundsAndEnvironment() {
        Donation donation = Donation.builder().campaign(campaign).build();
        plan.setState("FUNDRAISING");
        when(totals.source(plan, "BANK_TRANSFER")).thenReturn(sourceTotals(20));
        gate.reserveBank(donation, BigDecimal.valueOf(20));
        assertRejected(() -> gate.reserveBank(donation, BigDecimal.valueOf(21)));

        DonationCampaign withoutPlan = DonationCampaign.builder().clan(campaign.getClan()).build();
        Donation withoutPlanDonation = Donation.builder().campaign(withoutPlan).build();
        gate.reserveBank(withoutPlanDonation, BigDecimal.valueOf(21));
        gate.disposition(withoutPlanDonation, campaign, BigDecimal.ONE);
        gate.disposition(donation, withoutPlan, BigDecimal.valueOf(20));
        assertThat(gate.settled(null)).isFalse();

        DonationCampaign sameEvent = DonationCampaign.builder().clan(campaign.getClan()).event(campaign.getEvent()).build();
        gate.disposition(donation, sameEvent, BigDecimal.valueOf(21));
        Event otherEvent = new Event();
        otherEvent.setId(9L);
        sameEvent.setEvent(otherEvent);
        gate.disposition(donation, sameEvent, BigDecimal.valueOf(20));
        assertRejected(() -> gate.disposition(donation, sameEvent, BigDecimal.valueOf(21)));
        when(plans.findByEventIdAndClanId(9L, 2L)).thenReturn(Optional.of(EventFinancePlan.builder()
                .environment("SANDBOX").state("FUNDRAISING").build()));
        assertRejected(() -> gate.disposition(donation, sameEvent, BigDecimal.ONE));
    }

    @Test
    void bankReferenceLookupUsesTheActualEntryCount() {
        Query query = mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getSingleResult()).thenReturn(0L, 1L);
        assertThat(gate.expenseReferenceUsed(2L, "REF-1")).isFalse();
        assertThat(gate.expenseReferenceUsed(2L, "REF-1")).isTrue();
        org.mockito.Mockito.verify(query, org.mockito.Mockito.times(2)).setParameter("clan", 2L);
        org.mockito.Mockito.verify(query, org.mockito.Mockito.times(2)).setParameter("reference", "REF-1");
    }

    private static EventFinanceResponses.SourceTotals sourceTotals(long available) {
        BigDecimal zero = BigDecimal.ZERO;
        return new EventFinanceResponses.SourceTotals(zero, zero, zero, zero, zero, zero, zero, zero, zero,
                BigDecimal.valueOf(available));
    }

    private static void assertRejected(Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOf(EventFinanceException.class);
    }
}
