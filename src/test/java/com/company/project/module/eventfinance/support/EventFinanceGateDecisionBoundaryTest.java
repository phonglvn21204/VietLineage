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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventFinanceGateDecisionBoundaryTest {
    private final EventFinancePlanRepository plans = mock(EventFinancePlanRepository.class);
    private final EventFinanceTotals totals = mock(EventFinanceTotals.class);
    private final SePayBankHubProperties bank = new SePayBankHubProperties();
    private final EntityManager em = mock(EntityManager.class);
    private final EventFinanceGate gate = new EventFinanceGate(plans, totals, bank, em);

    private Clan clan;
    private Event event;
    private DonationCampaign campaign;
    private EventFinancePlan plan;

    @BeforeEach
    void setup() {
        clan = Clan.builder().id(1L).build();
        event = Event.builder().id(2L).clan(clan).financePlanRequired(true)
                .endTime(LocalDateTime.now().plusDays(2)).build();
        campaign = DonationCampaign.builder().id(3L).clan(clan).event(event)
                .closesAt(LocalDateTime.now().plusDays(3)).build();
        plan = EventFinancePlan.builder().id(4L).clan(clan).event(event).state("APPROVED")
                .environment("SANDBOX").budgetTotal(new BigDecimal("100")).budgetRevision(7).build();
        bank.setEnabled(false);
        bank.setCompletionRedirectUri("");
        when(plans.findByEventIdAndClanId(2L, 1L)).thenReturn(Optional.of(plan));
    }

    @Test
    void openingRequiresACompatiblePlanUnlessTheEventExplicitlyAllowsNone() {
        when(plans.findByEventIdAndClanId(2L, 1L)).thenReturn(Optional.empty());
        assertError("EVENT_FINANCE_STATE_CONFLICT", () -> gate.beforeOpen(campaign));

        event.setFinancePlanRequired(false);
        assertThatCode(() -> gate.beforeOpen(campaign)).doesNotThrowAnyException();
        assertThat(campaign.getFinancePlanId()).isNull();
    }

    @Test
    void openingRejectsEndedWrongStateWrongEnvironmentAndOversizedTargets() {
        event.setEndTime(LocalDateTime.now().minusMinutes(1));
        assertError("EVENT_FINANCE_COLLECTION_ENDED", () -> gate.beforeOpen(campaign));

        event.setEndTime(LocalDateTime.now().plusDays(2));
        plan.setState("DRAFT");
        assertError("EVENT_FINANCE_STATE_CONFLICT", () -> gate.beforeOpen(campaign));

        plan.setState("APPROVED");
        bank.setEnabled(true);
        bank.setBaseUrl("https://bankhub-api.sepay.vn");
        assertError("EVENT_FINANCE_STATE_CONFLICT", () -> gate.beforeOpen(campaign));

        bank.setEnabled(false);
        campaign.setTargetAmount(new BigDecimal("101"));
        assertError("EVENT_FINANCE_STATE_CONFLICT", () -> gate.beforeOpen(campaign));
    }

    @Test
    void validOpeningBindsBudgetRevisionAndDefaultsOnlyMissingTarget() {
        campaign.setTargetAmount(null);
        gate.beforeOpen(campaign);
        assertThat(campaign.getFinancePlanId()).isEqualTo(4L);
        assertThat(campaign.getFinanceBudgetRevision()).isEqualTo(7);
        assertThat(campaign.getTargetAmount()).isEqualByComparingTo("100");
        assertThat(plan.getState()).isEqualTo("FUNDRAISING");

        plan.setState("APPROVED");
        campaign.setTargetAmount(new BigDecimal("90"));
        gate.beforeOpen(campaign);
        assertThat(campaign.getTargetAmount()).isEqualByComparingTo("90");
    }

    @Test
    void contributionRefreshesEventAndEnforcesDeadlineStateAndEnvironment() {
        plan.setState("FUNDRAISING");
        LocalDateTime cutoff = gate.contribution(campaign, "SANDBOX");
        assertThat(cutoff).isEqualTo(event.getEndTime());
        verify(em).refresh(event, LockModeType.PESSIMISTIC_READ);

        plan.setState("APPROVED");
        assertError("EVENT_FINANCE_STATE_CONFLICT", () -> gate.contribution(campaign, "SANDBOX"));

        plan.setState("FUNDRAISING");
        assertError("EVENT_FINANCE_STATE_CONFLICT", () -> gate.contribution(campaign, "LIVE"));

        event.setEndTime(LocalDateTime.now().minusMinutes(1));
        assertError("EVENT_FINANCE_COLLECTION_ENDED", () -> gate.contribution(campaign, "SANDBOX"));
    }

    @Test
    void receiptCutoffUsesRecordedAutomaticCutoffWithoutRefreshingMutableEvent() {
        LocalDateTime recorded = LocalDateTime.now().minusHours(1);
        campaign.setAutoClosedCutoff(recorded);
        assertThat(gate.receiptCutoff(campaign)).isEqualTo(recorded);
        verify(em, never()).refresh(eq(event), eq(LockModeType.PESSIMISTIC_READ));
    }

    @Test
    void reserveBankRejectsSettledPlansAndInsufficientAvailableFunds() {
        Donation donation = Donation.builder().campaign(campaign).build();

        plan.setState("SETTLED");
        assertError("EVENT_FINANCE_STATE_CONFLICT", () -> gate.reserveBank(donation, BigDecimal.ONE));

        plan.setState("FUNDRAISING");
        when(totals.source(plan, "BANK_TRANSFER")).thenReturn(sourceTotals("20"));
        assertError("EVENT_FINANCE_INSUFFICIENT_FUNDS",
                () -> gate.reserveBank(donation, new BigDecimal("21")));
        assertThatCode(() -> gate.reserveBank(donation, new BigDecimal("20"))).doesNotThrowAnyException();

        when(plans.findByEventIdAndClanId(2L, 1L)).thenReturn(Optional.empty());
        assertThatCode(() -> gate.reserveBank(donation, new BigDecimal("999999"))).doesNotThrowAnyException();
    }

    @Test
    void dispositionsRejectCrossEnvironmentPlansAndReserveOnlyAcrossEvents() {
        Donation donation = Donation.builder().campaign(campaign).build();

        Event otherEvent = Event.builder().id(5L).clan(clan).endTime(LocalDateTime.now().plusDays(2)).build();
        DonationCampaign target = DonationCampaign.builder().id(6L).clan(clan).event(otherEvent).build();
        EventFinancePlan targetPlan = EventFinancePlan.builder().id(7L).clan(clan).event(otherEvent)
                .state("FUNDRAISING").environment("LIVE").budgetTotal(BigDecimal.TEN).budgetRevision(1).build();
        plan.setState("FUNDRAISING");
        when(plans.findByEventIdAndClanId(5L, 1L)).thenReturn(Optional.of(targetPlan));

        assertError("EVENT_FINANCE_STATE_CONFLICT",
                () -> gate.disposition(donation, target, BigDecimal.ONE));

        targetPlan.setEnvironment("SANDBOX");
        when(totals.source(plan, "BANK_TRANSFER")).thenReturn(sourceTotals("10"));
        assertThatCode(() -> gate.disposition(donation, target, BigDecimal.TEN)).doesNotThrowAnyException();

        DonationCampaign sameEvent = DonationCampaign.builder().id(8L).clan(clan).event(event).build();
        when(totals.source(plan, "BANK_TRANSFER")).thenReturn(sourceTotals("0"));
        assertThatCode(() -> gate.disposition(donation, sameEvent, new BigDecimal("999")))
                .doesNotThrowAnyException();
    }

    @Test
    void settledAndExpenseReferenceReadTheCurrentLockedFacts() {
        plan.setState("SETTLED");
        assertThat(gate.settled(campaign)).isTrue();
        plan.setState("APPROVED");
        assertThat(gate.settled(campaign)).isFalse();
        when(plans.findByEventIdAndClanId(2L, 1L)).thenReturn(Optional.empty());
        assertThat(gate.settled(campaign)).isFalse();

        Query query = mock(Query.class, RETURNS_SELF);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.getSingleResult()).thenReturn(1L, 0L);
        assertThat(gate.expenseReferenceUsed(1L, "REF-1")).isTrue();
        assertThat(gate.expenseReferenceUsed(1L, "REF-2")).isFalse();
    }

    private EventFinanceResponses.SourceTotals sourceTotals(String available) {
        BigDecimal zero = BigDecimal.ZERO;
        return new EventFinanceResponses.SourceTotals(zero, zero, zero, zero, zero, zero, zero, zero, zero,
                new BigDecimal(available));
    }

    private void assertError(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(EventFinanceException.class)
                .extracting("errorCode").isEqualTo(code);
    }
}
