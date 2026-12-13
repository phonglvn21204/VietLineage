package com.company.project.module.eventfinance.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.eventfinance.dto.request.EventFinanceRequests;
import com.company.project.module.eventfinance.entity.EventBudgetItem;
import com.company.project.module.eventfinance.entity.EventCashContribution;
import com.company.project.module.eventfinance.entity.EventExpense;
import com.company.project.module.eventfinance.entity.EventFinancePlan;
import com.company.project.module.eventfinance.entity.EventFinanceProofUpload;
import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.company.project.module.eventfinance.mapper.EventFinanceMapper;
import com.company.project.module.eventfinance.repository.EventBudgetItemRepository;
import com.company.project.module.eventfinance.repository.EventCashContributionRepository;
import com.company.project.module.eventfinance.repository.EventExpenseRepository;
import com.company.project.module.eventfinance.repository.EventFinanceCommandRepository;
import com.company.project.module.eventfinance.repository.EventFinanceEntryRepository;
import com.company.project.module.eventfinance.repository.EventFinancePlanRepository;
import com.company.project.module.eventfinance.repository.EventFinanceProofUploadRepository;
import com.company.project.module.eventfinance.support.EventFinanceAccess;
import com.company.project.module.eventfinance.support.EventFinanceReportReader;
import com.company.project.module.eventfinance.support.EventFinanceTotals;
import com.company.project.module.eventfinance.validator.EventFinanceInput;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Business decisions at mocked persistence boundaries; rollback and locks require integration tests. */
class EventFinanceDecisionBoundaryTest {
    private final EventFinanceAccess access = mock(EventFinanceAccess.class);
    private final EventFinanceTotals totals = mock(EventFinanceTotals.class);
    private final EventFinancePlanRepository plans = mock(EventFinancePlanRepository.class);
    private final EventBudgetItemRepository items = mock(EventBudgetItemRepository.class);
    private final EventCashContributionRepository cash = mock(EventCashContributionRepository.class);
    private final EventExpenseRepository expenses = mock(EventExpenseRepository.class);
    private final EventFinanceCommandRepository commands = mock(EventFinanceCommandRepository.class);
    private final EventFinanceEntryRepository entries = mock(EventFinanceEntryRepository.class);
    private final EventFinanceProofUploadRepository proofs = mock(EventFinanceProofUploadRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final EventFinanceServiceImpl service = new EventFinanceServiceImpl(access, totals, plans, items, cash,
            expenses, commands, entries, proofs, mock(EventFinanceMapper.class), mock(EventFinanceReportReader.class),
            new ObjectMapper().findAndRegisterModules(), em);
    private final User actor = User.builder().id(1L).build();
    private final Clan clan = Clan.builder().id(2L).owner(actor).build();
    private final Event event = Event.builder().id(3L).clan(clan).status(EventStatus.PUBLISHED)
            .endTime(LocalDateTime.now().plusDays(1)).build();
    private final EventFinancePlan plan = EventFinancePlan.builder().id(4L).clan(clan).event(event)
            .state("APPROVED").budgetRevision(1).budgetTotal(new BigDecimal("100")).build();
    private final EventBudgetItem item = EventBudgetItem.builder().id(5L).plan(plan).quantity(1)
            .unitCost(new BigDecimal("100")).plannedAmount(new BigDecimal("100")).name("Synthetic").build();

    @BeforeEach
    void setup() {
        when(access.caller(1L)).thenReturn(actor);
        when(access.owner(actor, 2L)).thenReturn(clan);
        when(access.event(clan, 3L, true)).thenReturn(event);
        when(access.plan(actor, 2L, 3L, true)).thenReturn(plan);
        when(items.findByPlanIdOrderByPosition(4L)).thenReturn(List.of(item));
        when(totals.budgetUsed(5L)).thenReturn(BigDecimal.ZERO);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancelled", "existing"})
    void anEventCannotReceiveAnAdditionalOrCancelledFinancePlan(String reason) {
        event.setStatus(reason.equals("cancelled") ? EventStatus.CANCELLED : EventStatus.PUBLISHED);
        when(plans.existsByEventId(3L)).thenReturn(reason.equals("existing"));
        assertError("EVENT_FINANCE_STATE_CONFLICT", () -> service.createPlan(1L, 2L, 3L, "synthetic-key",
                new EventFinanceRequests.Plan(null, "Synthetic", "Purpose", "SANDBOX", List.of())));
        verify(plans, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancelled", "duplicate", "missing", "wrong-id", "no-change", "zero-total", "over-limit", "committed-spend"})
    void budgetRevisionCannotLoseItemsIgnoreCommittedSpendOrCreateInvalidTotal(String invalid) {
        var revisions = List.of(new EventFinanceRequests.BudgetRevisionItem(5L, 2, new BigDecimal("100")));
        switch (invalid) {
            case "cancelled" -> event.setStatus(EventStatus.CANCELLED);
            case "duplicate" -> revisions = List.of(revisions.get(0), revisions.get(0));
            case "missing" -> revisions = List.of();
            case "wrong-id" -> revisions = List.of(new EventFinanceRequests.BudgetRevisionItem(99L, 2, BigDecimal.ONE));
            case "no-change" -> revisions = List.of(new EventFinanceRequests.BudgetRevisionItem(5L, 1, new BigDecimal("100")));
            case "zero-total" -> revisions = List.of(new EventFinanceRequests.BudgetRevisionItem(5L, 1, BigDecimal.ZERO));
            case "over-limit" -> revisions = List.of(new EventFinanceRequests.BudgetRevisionItem(5L, 2, EventFinanceInput.MAX_AMOUNT));
            case "committed-spend" -> {
                when(totals.budgetUsed(5L)).thenReturn(new BigDecimal("95"));
                revisions = List.of(new EventFinanceRequests.BudgetRevisionItem(5L, 1, new BigDecimal("90")));
            }
            default -> throw new IllegalArgumentException(invalid);
        }
        var command = new EventFinanceRequests.BudgetRevision(0, "Synthetic reason", revisions, List.of());
        String code = invalid.equals("cancelled") ? "EVENT_FINANCE_STATE_CONFLICT"
                : invalid.equals("committed-spend") ? "EVENT_FINANCE_BUDGET_EXCEEDED" : "INVALID_EVENT_FINANCE_REQUEST";
        assertError(code, () -> service.reviseBudget(1L, 2L, 3L, "synthetic-key", command));
        assertThat(plan.getBudgetRevision()).isEqualTo(1);
        assertThat(plan.getBudgetTotal()).isEqualByComparingTo("100");
        verify(commands, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "nonpositive", "cancelled"})
    void approvalRequiresARealPositiveBudgetOnAnActiveEvent(String invalid) {
        plan.setState("DRAFT");
        switch (invalid) {
            case "empty" -> when(items.findByPlanIdOrderByPosition(4L)).thenReturn(List.of());
            case "nonpositive" -> plan.setBudgetTotal(BigDecimal.ZERO);
            case "cancelled" -> event.setStatus(EventStatus.CANCELLED);
            default -> throw new IllegalArgumentException(invalid);
        }
        assertError("EVENT_FINANCE_STATE_CONFLICT", () -> service.planAction(1L, 2L, 3L, "synthetic-key", action("APPROVE", null)));
        assertThat(plan.getState()).isEqualTo("DRAFT");
        verify(commands, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void eachCategoryOfUnfinishedFinancialWorkIndependentlyBlocksSettlement(int pendingCategory) {
        plan.setState("CLOSED");
        event.setEndTime(LocalDateTime.now().minusDays(1));
        AtomicInteger queryIndex = new AtomicInteger();
        when(em.createNativeQuery(anyString())).thenAnswer(call -> {
            Query query = mock(Query.class, RETURNS_SELF);
            when(query.getSingleResult()).thenReturn(queryIndex.incrementAndGet() == pendingCategory ? 1L : 0L);
            return query;
        });
        assertError("EVENT_FINANCE_STATE_CONFLICT", () -> service.planAction(1L, 2L, 3L, "synthetic-key", action("SETTLE", null)));
        assertThat(queryIndex.get()).isEqualTo(pendingCategory);
        assertThat(plan.getState()).isEqualTo("CLOSED");
        assertThat(plan.getSettlementJson()).isNull();
        verify(commands, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-id", "missing", "not-ready", "purpose", "cash", "expense", "version", "consumed"})
    void cashConfirmationNeedsAnUnusedVerifiedProofBoundToThatExactReceiptRevision(String invalid) {
        plan.setState("FUNDRAISING");
        var receipt = EventCashContribution.builder().id(6L).plan(plan).clan(clan).state("PENDING")
                .amount(BigDecimal.TEN).refundedAmount(BigDecimal.ZERO).build();
        var proof = EventFinanceProofUpload.builder().id(7L).plan(plan).cashContribution(receipt).state("READY")
                .purpose("CASH_RECEIPT").targetVersion(0).build();
        when(cash.findByIdAndPlanId(6L, 4L)).thenReturn(Optional.of(receipt));
        when(proofs.findByIdAndPlanId(7L, 4L)).thenReturn(invalid.equals("missing") ? Optional.empty() : Optional.of(proof));
        switch (invalid) {
            case "not-ready" -> proof.setState("PENDING");
            case "purpose" -> proof.setPurpose("CASH_REFUND");
            case "cash" -> proof.setCashContribution(EventCashContribution.builder().id(99L).build());
            case "expense" -> proof.setExpense(EventExpense.builder().id(99L).build());
            case "version" -> proof.setTargetVersion(1);
            case "consumed" -> when(entries.existsByProofId(7L)).thenReturn(true);
            case "missing-id", "missing" -> { }
            default -> throw new IllegalArgumentException(invalid);
        }
        assertError("EVENT_FINANCE_PROOF_REQUIRED", () -> service.cashAction(1L, 2L, 3L, 6L, "synthetic-key",
                action("CONFIRM", invalid.equals("missing-id") ? null : 7L)));
        assertThat(receipt.getState()).isEqualTo("PENDING");
        verify(entries, never()).saveAndFlush(any());
        verify(commands, never()).saveAndFlush(any());
    }

    @Test
    void collectionDeadlineCannotExtendPastEventEndAndCanBeExplicitlyCleared() {
        LocalDateTime end = event.getEndTime();
        assertError("INVALID_EVENT_FINANCE_REQUEST", () -> service.collectionDeadline(1L, 2L, 3L, "invalid-key",
                new EventFinanceRequests.CollectionDeadline(0, "Synthetic", end.plusSeconds(1))));
        plan.setCollectionClosesAt(end.minusHours(1));
        var result = service.collectionDeadline(1L, 2L, 3L, "valid-key",
                new EventFinanceRequests.CollectionDeadline(0, "Synthetic", null));
        assertThat(plan.getCollectionClosesAt()).isNull();
        assertThat(result.resourceId()).isEqualTo(4L);
        verify(commands).saveAndFlush(any());
    }

    private EventFinanceRequests.Action action(String name, Long proof) {
        return new EventFinanceRequests.Action(0, name, "Synthetic", proof, BigDecimal.ONE, "reference", null);
    }

    private void assertError(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(EventFinanceException.class)
                .satisfies(error -> assertThat(((EventFinanceException) error).getErrorCode()).isEqualTo(code));
    }
}
