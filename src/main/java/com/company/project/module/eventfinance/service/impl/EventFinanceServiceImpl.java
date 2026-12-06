package com.company.project.module.eventfinance.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.model.DonationWindow;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.eventfinance.dto.request.EventFinanceRequests;
import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;
import com.company.project.module.eventfinance.entity.EventBudgetItem;
import com.company.project.module.eventfinance.entity.EventCashContribution;
import com.company.project.module.eventfinance.entity.EventExpense;
import com.company.project.module.eventfinance.entity.EventFinanceCommand;
import com.company.project.module.eventfinance.entity.EventFinanceEntry;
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
import com.company.project.module.eventfinance.service.EventFinanceService;
import com.company.project.module.eventfinance.support.EventCollectionWindow;
import com.company.project.module.eventfinance.support.EventFinanceAccess;
import com.company.project.module.eventfinance.validator.EventFinanceInput;
import com.company.project.module.eventfinance.support.EventFinanceReportReader;
import com.company.project.module.eventfinance.support.EventFinanceTotals;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventFinanceServiceImpl implements EventFinanceService {
    private final EventFinanceAccess access;
    private final EventFinanceTotals totals;
    private final EventFinancePlanRepository plans;
    private final EventBudgetItemRepository items;
    private final EventCashContributionRepository cash;
    private final EventExpenseRepository expenses;
    private final EventFinanceCommandRepository commands;
    private final EventFinanceEntryRepository entries;
    private final EventFinanceProofUploadRepository proofs;
    private final EventFinanceMapper mapper;
    private final EventFinanceReportReader reports;
    private final ObjectMapper json;
    private final EntityManager em;

    @Override
    @Transactional
    public EventFinanceResponses.Command createPlan(
            Long caller, Long clanId, Long eventId, String key, EventFinanceRequests.Plan r) {
        User actor = access.caller(caller);
        Clan clan = access.owner(actor, clanId);
        var event = access.event(clan, eventId, true);
        String op = "CREATE_PLAN:" + clanId + ":" + eventId;
        var replay = replay(actor, key, op, r);
        if (replay != null) {
            return replay;
        }
        if (event.getStatus() == EventStatus.CANCELLED || plans.existsByEventId(eventId)) {
            throw EventFinanceException.conflict();
        }
        EventFinancePlan plan =
                plans.saveAndFlush(
                        EventFinancePlan.builder()
                                .clan(clan)
                                .event(event)
                                .name(r.name())
                                .purpose(r.purpose())
                                .environment(r.environment())
                                .state("DRAFT")
                                .budgetRevision(1)
                                .budgetTotal(total(r.items()))
                                .createdBy(actor)
                                .build());
        applyItems(plan, r.items());
        return record(
                actor,
                plan,
                key,
                op,
                r,
                "PLAN",
                plan.getId(),
                plan.getVersion(),
                "DRAFT",
                r.purpose(),
                null);
    }

    @Override
    @Transactional
    public EventFinanceResponses.Command updatePlan(
            Long caller, Long clan, Long event, String key, EventFinanceRequests.Plan r) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.plan(actor, clan, event, true);
        String op = "UPDATE_PLAN:" + p.getId();
        var replay = replay(actor, key, op, r);
        if (replay != null) {
            return replay;
        }
        EventFinanceAccess.version(p.getVersion(), r.expectedVersion());
        state(p.getState(), "DRAFT");
        // Resolve all references before removing a draft budget.
        for (var item : r.items()) {
            if (item.assigneeId() != null) {
                access.member(item.assigneeId(), p.getClan());
            }
        }
        items.deleteByPlanId(p.getId());
        items.flush();
        p.setName(r.name());
        p.setPurpose(r.purpose());
        p.setEnvironment(r.environment());
        p.setBudgetTotal(total(r.items()));
        p.setBudgetRevision(p.getBudgetRevision() + 1);
        applyItems(p, r.items());
        touch(p);
        em.flush();
        return record(
                actor,
                p,
                key,
                op,
                r,
                "PLAN",
                p.getId(),
                p.getVersion(),
                p.getState(),
                r.purpose(),
                null);
    }

    @Override
    @Transactional
    public EventFinanceResponses.Command reviseBudget(Long caller, Long clan, Long event, String key,
            EventFinanceRequests.BudgetRevision r) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.plan(actor, clan, event, true);
        String op = "PLAN_REVISE_BUDGET:" + p.getId();
        var replay = replay(actor, key, op, r);
        if (replay != null) {
            return replay;
        }
        EventFinanceAccess.version(p.getVersion(), r.expectedVersion());
        state(p.getState(), "APPROVED", "FUNDRAISING", "CLOSED");
        if (p.getEvent().getStatus() == EventStatus.CANCELLED) {
            throw EventFinanceException.conflict();
        }
        var current = items.findByPlanIdOrderByPosition(p.getId());
        var requested = new HashMap<Long, EventFinanceRequests.BudgetRevisionItem>();
        for (var row : r.items()) {
            if (requested.putIfAbsent(row.id(), row) != null) {
                throw EventFinanceException.invalid();
            }
        }
        if (current.size() != requested.size()) {
            throw EventFinanceException.invalid();
        }
        var changes = new ArrayList<EventFinanceResponses.BudgetItemChange>();
        BigDecimal total = BigDecimal.ZERO;
        for (var item : current) {
            var row = requested.get(item.getId());
            if (row == null) {
                throw EventFinanceException.invalid();
            }
            BigDecimal amount = row.unitCost().multiply(BigDecimal.valueOf(row.quantity()));
            if (amount.compareTo(totals.budgetUsed(item.getId())) < 0) {
                throw EventFinanceException.budget();
            }
            total = total.add(amount);
            if (row.quantity() != item.getQuantity() || row.unitCost().compareTo(item.getUnitCost()) != 0) {
                changes.add(new EventFinanceResponses.BudgetItemChange(item.getId(), item.getName(),
                        item.getQuantity(), row.quantity(), item.getUnitCost(), row.unitCost(),
                        item.getPlannedAmount(), amount));
                item.setQuantity(row.quantity());
                item.setUnitCost(row.unitCost());
                item.setPlannedAmount(amount);
            }
        }
        total = total.add(total(r.newItems()));
        if ((changes.isEmpty() && r.newItems().isEmpty())
                || total.signum() <= 0 || total.compareTo(EventFinanceInput.MAX_AMOUNT) > 0) {
            throw EventFinanceException.invalid();
        }
        int position = current.stream().mapToInt(EventBudgetItem::getPosition).max().orElse(-1) + 1;
        for (var addition : r.newItems()) {
            var item = appendBudgetItem(p, position++, addition);
            changes.add(new EventFinanceResponses.BudgetItemChange(item.getId(), item.getName(),
                    0, item.getQuantity(), BigDecimal.ZERO, item.getUnitCost(),
                    BigDecimal.ZERO, item.getPlannedAmount()));
        }
        var change = new EventFinanceResponses.BudgetChange(p.getBudgetRevision(),
                p.getBudgetRevision() + 1, p.getBudgetTotal(), total, List.copyOf(changes));
        p.setBudgetRevision(change.newRevision());
        p.setBudgetTotal(total);
        touch(p);
        em.flush();
        var response = new EventFinanceResponses.Command("PLAN", p.getId(), p.getVersion(), p.getState());
        commands.saveAndFlush(EventFinanceCommand.builder().plan(p).clan(p.getClan()).actor(actor)
                .idempotencyKey(key).requestDigest(digest(op, r)).operation(op).resourceId(p.getId())
                .reason(r.reason()).responseJson(write(response)).budgetChangeJson(write(change)).build());
        return response;
    }

    @Override
    @Transactional
    public EventFinanceResponses.Command collectionDeadline(Long caller, Long clan, Long event, String key,
            EventFinanceRequests.CollectionDeadline r) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.plan(actor, clan, event, true);
        String op = "PLAN_COLLECTION_DEADLINE:" + p.getId();
        var replay = replay(actor, key, op, r);
        if (replay != null) {
            return replay;
        }
        EventFinanceAccess.version(p.getVersion(), r.expectedVersion());
        state(p.getState(), "DRAFT", "APPROVED", "FUNDRAISING");
        if (p.getEvent().getStatus() == EventStatus.CANCELLED) {
            throw EventFinanceException.conflict();
        }
        if ("FUNDRAISING".equals(p.getState())) {
            EventCollectionWindow.requireIntake(p, now());
        }
        LocalDateTime end = p.getEvent().getEndTime();
        if (r.closesAt() != null && end != null && r.closesAt().isAfter(end)) {
            throw EventFinanceException.invalid();
        }
        p.setCollectionClosesAt(r.closesAt());
        touch(p);
        em.flush();
        return record(actor, p, key, op, r, "PLAN", p.getId(), p.getVersion(), p.getState(), r.reason(), null);
    }

    @Override
    @Transactional
    public EventFinanceResponses.Command planAction(
            Long caller, Long clan, Long event, String key, EventFinanceRequests.Action r) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.plan(actor, clan, event, true);
        String op = "PLAN_" + r.action() + ":" + p.getId();
        var replay = replay(actor, key, op, r);
        if (replay != null) {
            return replay;
        }
        EventFinanceAccess.version(p.getVersion(), r.expectedVersion());
        EventFinanceAccess.mutable(p);
        switch (r.action()) {
            case "APPROVE" -> {
                state(p.getState(), "DRAFT");
                if (items.findByPlanIdOrderByPosition(p.getId()).isEmpty()
                        || p.getBudgetTotal().signum() <= 0
                        || p.getEvent().getStatus() == EventStatus.CANCELLED) {
                    throw EventFinanceException.conflict();
                }
                p.setState("APPROVED");
                p.setApprovedBy(actor);
                p.setApprovedAt(now());
            }
            case "OPEN" -> {
                state(p.getState(), "APPROVED");
                published(p);
                EventCollectionWindow.requireIntake(p, now());
                p.setState("FUNDRAISING");
            }
            case "CLOSE" -> {
                state(p.getState(), "FUNDRAISING");
                if (count(
                                "select count(*) from donation_campaigns where event_id=:event and"
                                    + " status='OPEN'",
                                p)
                        != 0) {
                    throw EventFinanceException.conflict();
                }
                p.setState("CLOSED");
                p.setCollectionClosedAt(now());
                p.setCollectionCloseMode("MANUAL");
            }
            case "SETTLE" -> settle(actor, p);
            default -> throw EventFinanceException.invalid();
        }
        touch(p);
        em.flush();
        return record(
                actor,
                p,
                key,
                op,
                r,
                "PLAN",
                p.getId(),
                p.getVersion(),
                p.getState(),
                r.reason(),
                null);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public EventFinanceResponses.Plan plan(Long caller, Long clan, Long event) {
        EventFinancePlan p = access.plan(access.caller(caller), clan, event, false);
        return mapper.plan(p, items.findByPlanIdOrderByPosition(p.getId()));
    }

    @Override
    @Transactional
    public EventFinanceResponses.Command progress(
            Long caller,
            Long clan,
            Long event,
            Long itemId,
            String key,
            EventFinanceRequests.Progress r) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.plan(actor, clan, event, true);
        String op = "WORK_PROGRESS:" + itemId;
        var replay = replay(actor, key, op, r);
        if (replay != null) {
            return replay;
        }
        EventFinanceAccess.mutable(p);
        EventBudgetItem item = item(p, itemId);
        EventFinanceAccess.version(item.getVersion(), r.expectedVersion());
        item.setWorkState(r.workState());
        item.setWorkUpdatedBy(actor);
        touch(p);
        em.flush();
        return record(
                actor,
                p,
                key,
                op,
                r,
                "BUDGET_ITEM",
                item.getId(),
                item.getVersion(),
                item.getWorkState(),
                "Work progress updated",
                null);
    }

    @Override
    @Transactional
    public EventFinanceResponses.Command createCash(
            Long caller, Long clan, Long event, String key, EventFinanceRequests.Cash r) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.plan(actor, clan, event, true);
        String op = "CREATE_CASH:" + p.getId();
        var replay = replay(actor, key, op, r);
        if (replay != null) {
            return replay;
        }
        EventFinanceAccess.version(p.getVersion(), r.expectedVersion());
        state(p.getState(), "FUNDRAISING");
        published(p);
        EventCollectionWindow.requireIntake(p, now());
        occurred(r.receivedAt());
        User donor = access.member(r.donorId(), p.getClan());
        User collector = access.member(r.collectedById(), p.getClan());
        if (cash.existsByClanIdAndReceiptNumber(p.getClan().getId(), r.receiptNumber())) {
            throw EventFinanceException.command();
        }
        EventCashContribution c =
                cash.saveAndFlush(
                        EventCashContribution.builder()
                                .plan(p)
                                .clan(p.getClan())
                                .donor(donor)
                                .collectedBy(collector)
                                .recordedBy(actor)
                                .receiptNumber(r.receiptNumber())
                                .amount(r.amount())
                                .refundedAmount(BigDecimal.ZERO)
                                .state("PENDING")
                                .note(r.note())
                                .receivedAt(r.receivedAt())
                                .build());
        touch(p);
        em.flush();
        return record(
                actor,
                p,
                key,
                op,
                r,
                "CASH_CONTRIBUTION",
                c.getId(),
                c.getVersion(),
                c.getState(),
                r.note(),
                null);
    }

    @Override
    @Transactional
    public EventFinanceResponses.Command cashAction(
            Long caller,
            Long clan,
            Long event,
            Long cashId,
            String key,
            EventFinanceRequests.Action r) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.plan(actor, clan, event, true);
        String op = "CASH_" + r.action() + ":" + cashId;
        var replay = replay(actor, key, op, r);
        if (replay != null) {
            return replay;
        }
        EventFinanceAccess.mutable(p);
        EventCashContribution c =
                cash.findByIdAndPlanId(cashId, p.getId())
                        .orElseThrow(DonationAuthorization::notFound);
        EventFinanceAccess.version(c.getVersion(), r.expectedVersion());
        EntrySpec entry = null;
        switch (r.action()) {
            case "CONFIRM" -> {
                state(c.getState(), "PENDING");
                state(p.getState(), "FUNDRAISING", "CLOSED");
                var proof = proof(p, r.proofId(), "CASH_RECEIPT", c.getId(), null, c.getVersion());
                c.setState("CONFIRMED");
                c.setConfirmedBy(actor);
                c.setConfirmedAt(now());
                entry =
                        new EntrySpec(
                                "CASH_RECEIPT",
                                "CASH",
                                c.getAmount(),
                                c,
                                null,
                                proof,
                                c.getReceiptNumber(),
                                c.getReceivedAt());
            }
            case "REJECT" -> {
                state(c.getState(), "PENDING");
                c.setState("REJECTED");
                c.setDecisionReason(r.reason());
            }
            case "REFUND" -> {
                state(c.getState(), "CONFIRMED");
                occurred(r.occurredAt());
                if (r.occurredAt().isBefore(c.getReceivedAt())
                        || r.amount().compareTo(c.getAmount().subtract(c.getRefundedAmount()))
                                > 0) {
                    throw EventFinanceException.funds();
                }
                requireFunds(p, "CASH", r.amount());
                var proof = proof(p, r.proofId(), "CASH_REFUND", c.getId(), null, c.getVersion());
                c.setRefundedAmount(c.getRefundedAmount().add(r.amount()));
                entry =
                        new EntrySpec(
                                "CASH_REFUND",
                                "CASH",
                                r.amount(),
                                c,
                                null,
                                proof,
                                r.reference(),
                                r.occurredAt());
            }
            default -> throw EventFinanceException.invalid();
        }
        touch(p);
        em.flush();
        return record(
                actor,
                p,
                key,
                op,
                r,
                "CASH_CONTRIBUTION",
                c.getId(),
                c.getVersion(),
                c.getState(),
                r.reason(),
                entry);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public EventFinanceResponses.Cash cash(Long caller, Long clan, Long event, Long cashId) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.ownReceiptPlan(actor, clan, event);
        EventCashContribution c =
                cash.findByIdAndPlanId(cashId, p.getId())
                        .orElseThrow(DonationAuthorization::notFound);
        access.requireOwnerOrDonor(actor, p, c.getDonor());
        return mapper.cash(c);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<EventFinanceResponses.Cash> cashList(
            Long caller, Long clan, Long event, Pageable page) {
        EventFinancePlan p = access.plan(access.caller(caller), clan, event, true);
        var result = cash.findByPlanId(p.getId(), page);
        return PageResponse.from(result, result.stream().map(mapper::cash).toList());
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<EventFinanceResponses.Cash> cashMine(
            Long caller, Long clan, Long event, Pageable page) {
        User actor = access.caller(caller);
        var p = access.ownReceiptPlan(actor, clan, event);
        var result = cash.findByPlanIdAndDonorId(p.getId(), actor.getId(), page);
        return PageResponse.from(result, result.stream().map(mapper::cash).toList());
    }

    @Override
    @Transactional
    public EventFinanceResponses.Command createExpense(
            Long caller, Long clan, Long event, String key, EventFinanceRequests.Expense r) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.plan(actor, clan, event, true);
        String op = "CREATE_EXPENSE:" + p.getId();
        var replay = replay(actor, key, op, r);
        if (replay != null) {
            return replay;
        }
        EventFinanceAccess.version(p.getVersion(), r.expectedVersion());
        state(p.getState(), "FUNDRAISING", "CLOSED");
        EventBudgetItem item = item(p, r.budgetItemId());
        EventExpense e =
                expenses.saveAndFlush(
                        EventExpense.builder()
                                .plan(p)
                                .budgetItem(item)
                                .description(r.description())
                                .payee(r.payee())
                                .method(r.method())
                                .state("DRAFT")
                                .amount(r.amount())
                                .returnedAmount(BigDecimal.ZERO)
                                .createdBy(actor)
                                .build());
        touch(p);
        em.flush();
        return record(
                actor,
                p,
                key,
                op,
                r,
                "EXPENSE",
                e.getId(),
                e.getVersion(),
                e.getState(),
                r.description(),
                null);
    }

    @Override
    @Transactional
    public EventFinanceResponses.Command updateExpense(
            Long caller,
            Long clan,
            Long event,
            Long expenseId,
            String key,
            EventFinanceRequests.Expense r) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.plan(actor, clan, event, true);
        String op = "UPDATE_EXPENSE:" + expenseId;
        var replay = replay(actor, key, op, r);
        if (replay != null) {
            return replay;
        }
        EventFinanceAccess.mutable(p);
        EventExpense e = expense(p, expenseId);
        EventFinanceAccess.version(e.getVersion(), r.expectedVersion());
        state(e.getState(), "DRAFT", "REJECTED");
        EventBudgetItem item = item(p, r.budgetItemId());
        e.setBudgetItem(item);
        e.setDescription(r.description());
        e.setPayee(r.payee());
        e.setMethod(r.method());
        e.setAmount(r.amount());
        e.setState("DRAFT");
        touch(p);
        em.flush();
        return record(
                actor,
                p,
                key,
                op,
                r,
                "EXPENSE",
                e.getId(),
                e.getVersion(),
                e.getState(),
                r.description(),
                null);
    }

    @Override
    @Transactional
    public EventFinanceResponses.Command expenseAction(
            Long caller,
            Long clan,
            Long event,
            Long expenseId,
            String key,
            EventFinanceRequests.Action r) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.plan(actor, clan, event, true);
        String op = "EXPENSE_" + r.action() + ":" + expenseId;
        var replay = replay(actor, key, op, r);
        if (replay != null) {
            return replay;
        }
        EventFinanceAccess.mutable(p);
        EventExpense e = expense(p, expenseId);
        EventFinanceAccess.version(e.getVersion(), r.expectedVersion());
        EntrySpec entry = null;
        switch (r.action()) {
            case "SUBMIT" -> {
                state(e.getState(), "DRAFT");
                e.setState("SUBMITTED");
            }
            case "APPROVE" -> {
                state(e.getState(), "SUBMITTED");
                if (totals.budgetUsed(e.getBudgetItem().getId())
                                .add(e.getAmount())
                                .compareTo(e.getBudgetItem().getPlannedAmount())
                        > 0) {
                    throw EventFinanceException.budget();
                }
                requireFunds(p, e.getMethod(), e.getAmount());
                e.setState("APPROVED");
                e.setApprovedBy(actor);
                e.setApprovedAt(now());
                e.setDecisionReason(r.reason());
            }
            case "REJECT" -> {
                state(e.getState(), "SUBMITTED");
                e.setState("REJECTED");
                e.setDecisionReason(r.reason());
            }
            case "CANCEL" -> {
                state(e.getState(), "DRAFT", "SUBMITTED", "APPROVED", "REJECTED");
                e.setState("CANCELLED");
                e.setDecisionReason(r.reason());
            }
            case "RECORD_PAYMENT" -> {
                state(e.getState(), "APPROVED");
                occurred(r.occurredAt());
                var proof =
                        proof(p, r.proofId(), "EXPENSE_PAYMENT", null, e.getId(), e.getVersion());
                rejectConsumedBankReference(p, e.getMethod(), r.reference());
                e.setState("PAID");
                e.setPaidBy(actor);
                e.setPaidAt(r.occurredAt());
                e.setPaymentReference(r.reference());
                entry =
                        new EntrySpec(
                                "EXPENSE_PAYMENT",
                                e.getMethod(),
                                e.getAmount(),
                                null,
                                e,
                                proof,
                                r.reference(),
                                r.occurredAt());
            }
            case "RECORD_RETURN" -> {
                state(e.getState(), "PAID");
                occurred(r.occurredAt());
                if (r.amount().compareTo(e.getAmount().subtract(e.getReturnedAmount())) > 0
                        || r.occurredAt().isBefore(e.getPaidAt())) {
                    throw EventFinanceException.funds();
                }
                var proof =
                        proof(p, r.proofId(), "EXPENSE_RETURN", null, e.getId(), e.getVersion());
                e.setReturnedAmount(e.getReturnedAmount().add(r.amount()));
                entry =
                        new EntrySpec(
                                "EXPENSE_RETURN",
                                e.getMethod(),
                                r.amount(),
                                null,
                                e,
                                proof,
                                r.reference(),
                                r.occurredAt());
            }
            default -> throw EventFinanceException.invalid();
        }
        touch(p);
        em.flush();
        return record(
                actor,
                p,
                key,
                op,
                r,
                "EXPENSE",
                e.getId(),
                e.getVersion(),
                e.getState(),
                r.reason(),
                entry);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<EventFinanceResponses.Expense> expenses(
            Long caller, Long clan, Long event, Pageable page) {
        User actor = access.caller(caller);
        EventFinancePlan p = access.plan(actor, clan, event, false);
        boolean owner = access.isOwner(actor, p.getClan());
        var result =
                owner
                        ? expenses.findByPlanId(p.getId(), page)
                        : expenses.findByPlanIdAndStateIn(
                                p.getId(), List.of("APPROVED", "PAID"), page);
        return PageResponse.from(
                result, result.stream().map(e -> mapper.expense(e, owner)).toList());
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public EventFinanceResponses.Expense expense(Long caller, Long clan, Long event, Long id) {
        User actor = access.caller(caller);
        var p = access.plan(actor, clan, event, false);
        boolean owner = access.isOwner(actor, p.getClan());
        EventExpense expense = expense(p, id);
        if (!owner && !Set.of("APPROVED", "PAID").contains(expense.getState())) {
            throw DonationAuthorization.notFound();
        }
        return mapper.expense(expense, owner);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<EventFinanceResponses.Audit> history(
            Long caller, Long clan, Long event, Pageable page) {
        var p = access.plan(access.caller(caller), clan, event, true);
        var result = commands.findByPlanId(p.getId(), page);
        return PageResponse.from(
                result,
                result.stream()
                        .map(
                                c -> {
                                    try {
                                        return new EventFinanceResponses.Audit(
                                                c.getId(),
                                                c.getActor() == null ? null : c.getActor().getId(),
                                                c.getActor() == null ? null : c.getActor().getFullName(),
                                                c.getOperation(),
                                                c.getReason(),
                                                json.readValue(
                                                        c.getResponseJson(),
                                                        EventFinanceResponses.Command.class),
                                                c.getCreatedAt(),
                                                c.getBudgetChangeJson() == null ? null : json.readValue(
                                                        c.getBudgetChangeJson(), EventFinanceResponses.BudgetChange.class));
                                    } catch (JsonProcessingException failure) {
                                        throw EventFinanceException.conflict();
                                    }
                                })
                        .toList());
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<EventFinanceResponses.Entry> entries(
            Long caller, Long clan, Long event, Pageable page) {
        EventFinancePlan p = access.plan(access.caller(caller), clan, event, true);
        var result = entries.findByPlanId(p.getId(), page);
        return PageResponse.from(result, result.stream().map(mapper::entry).toList());
    }

    private void settle(User actor, EventFinancePlan p) {
        state(p.getState(), "CLOSED");
        LocalDateTime end = p.getEvent().getEndTime();
        if (end == null) {
            throw EventFinanceException.eventEndRequired();
        }
        if (end.isAfter(now())
                || count(
                                "select count(*) from event_cash_contributions where plan_id=:plan"
                                    + " and state='PENDING'",
                                p)
                        != 0
                || count(
                                "select count(*) from event_expenses where plan_id=:plan and state"
                                    + " in ('DRAFT','SUBMITTED','APPROVED')",
                                p)
                        != 0
                || count(
                                "select count(*) from donation_campaigns where event_id=:event and"
                                    + " status='OPEN'",
                                p)
                        != 0
                || count(
                                "select count(*) from donations d join donation_campaigns c on"
                                    + " c.id=d.campaign_id where c.event_id=:event and"
                                    + " d.status='PENDING'",
                                p)
                        != 0
                || count(
                                "select count(*) from donation_refund_requests r join donations d"
                                    + " on d.id=r.donation_id join donation_campaigns c on"
                                    + " c.id=d.campaign_id where c.event_id=:event and r.status in"
                                    + " ('REQUESTED','APPROVED','PARTIALLY_COMPLETED')",
                                p)
                        != 0) {
            throw EventFinanceException.conflict();
        }
        if (totals.source(p, "BANK_TRANSFER").refundReserved().signum() != 0) {
            throw EventFinanceException.conflict();
        }
        ObjectNode snapshot = json.valueToTree(reports.current(p));
        snapshot.put("state", "SETTLED");
        String snapshotJson = write(snapshot);
        p.setState("SETTLED");
        p.setSettledBy(actor);
        p.setSettledAt(now());
        p.setSettlementJson(snapshotJson);
    }

    private EventBudgetItem item(EventFinancePlan p, Long id) {
        DonationAuthorization.requireId(id);
        return items.findById(id)
                .filter(i -> i.getPlan().getId().equals(p.getId()))
                .orElseThrow(DonationAuthorization::notFound);
    }

    private EventExpense expense(EventFinancePlan p, Long id) {
        DonationAuthorization.requireId(id);
        return expenses.findByIdAndPlanId(id, p.getId())
                .orElseThrow(DonationAuthorization::notFound);
    }

    private EventFinanceProofUpload proof(
            EventFinancePlan p,
            Long id,
            String purpose,
            Long cashId,
            Long expenseId,
            long targetVersion) {
        if (id == null) {
            throw EventFinanceException.proof();
        }
        var proof =
                proofs.findByIdAndPlanId(id, p.getId()).orElseThrow(EventFinanceException::proof);
        Long boundCash =
                proof.getCashContribution() == null ? null : proof.getCashContribution().getId();
        Long boundExpense = proof.getExpense() == null ? null : proof.getExpense().getId();
        if (!proof.getState().equals("READY")
                || !proof.getPurpose().equals(purpose)
                || !Objects.equals(cashId, boundCash)
                || !Objects.equals(expenseId, boundExpense)
                || proof.getTargetVersion() != targetVersion
                || entries.existsByProofId(id)) {
            throw EventFinanceException.proof();
        }
        return proof;
    }

    private void requireFunds(EventFinancePlan p, String method, BigDecimal amount) {
        if (totals.source(p, method).available().compareTo(amount) < 0) {
            throw EventFinanceException.funds();
        }
    }

    private void rejectConsumedBankReference(EventFinancePlan p, String method, String reference) {
        if (method.equals("BANK_TRANSFER")) {
            long consumed =
                    ((Number)
                                    em.createNativeQuery(
                                                    "select count(*) from"
                                                        + " donation_bank_transactions b join"
                                                        + " donations d on d.id=b.donation_id where"
                                                        + " d.clan_id=:clan and b.direction='OUT'"
                                                        + " and b.reference_value=:reference")
                                            .setParameter("clan", p.getClan().getId())
                                            .setParameter("reference", reference)
                                            .getSingleResult())
                            .longValue();
            if (consumed > 0) {
                throw EventFinanceException.command();
            }
        }
    }

    private long count(String sql, EventFinancePlan p) {
        var query = em.createNativeQuery(sql);
        if (sql.contains(":plan")) {
            query.setParameter("plan", p.getId());
        }
        if (sql.contains(":event")) {
            query.setParameter("event", p.getEvent().getId());
        }
        return ((Number) query.getSingleResult()).longValue();
    }

    private EventFinanceResponses.Command replay(
            User actor, String key, String operation, Object request) {
        var previous = commands.findByActorIdAndIdempotencyKey(actor.getId(), key);
        if (previous.isEmpty()) {
            return null;
        }
        if (!previous.get().getRequestDigest().equals(digest(operation, request))) {
            throw EventFinanceException.command();
        }
        try {
            return json.readValue(
                    previous.get().getResponseJson(), EventFinanceResponses.Command.class);
        } catch (JsonProcessingException failure) {
            throw EventFinanceException.conflict();
        }
    }

    private EventFinanceResponses.Command record(
            User actor,
            EventFinancePlan p,
            String key,
            String op,
            Object request,
            String type,
            Long id,
            long version,
            String state,
            String reason,
            EntrySpec spec) {
        if (spec != null
                && entries.existsByClanIdAndMethodAndReferenceValue(
                        p.getClan().getId(), spec.method(), spec.reference())) {
            throw EventFinanceException.command();
        }
        EventFinanceResponses.Command response =
                new EventFinanceResponses.Command(type, id, version, state);
        var command =
                commands.saveAndFlush(
                        EventFinanceCommand.builder()
                                .plan(p)
                                .clan(p.getClan())
                                .actor(actor)
                                .idempotencyKey(key)
                                .requestDigest(digest(op, request))
                                .operation(op)
                                .resourceId(id)
                                .reason(reason)
                                .responseJson(write(response))
                                .build());
        if (spec != null) {
            entries.saveAndFlush(
                    EventFinanceEntry.builder()
                            .plan(p)
                            .clan(p.getClan())
                            .command(command)
                            .proof(spec.proof())
                            .actor(actor)
                            .cashContribution(spec.cash())
                            .expense(spec.expense())
                            .kind(spec.kind())
                            .method(spec.method())
                            .amount(spec.amount())
                            .referenceValue(spec.reference())
                            .reason(reason)
                            .occurredAt(spec.occurredAt())
                            .build());
        }
        return response;
    }

    private String digest(String operation, Object value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            (operation + ":" + write(value))
                                                    .getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw EventFinanceException.invalid();
        }
    }

    private BigDecimal total(List<EventFinanceRequests.BudgetItem> rows) {
        return rows.stream()
                .map(r -> r.unitCost().multiply(BigDecimal.valueOf(r.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private void applyItems(EventFinancePlan p, List<EventFinanceRequests.BudgetItem> rows) {
        int position = 0;
        for (var r : rows) {
            appendBudgetItem(p, position++, r);
        }
        items.flush();
    }

    private EventBudgetItem appendBudgetItem(EventFinancePlan plan, int position,
            EventFinanceRequests.BudgetItem row) {
        User assignee = row.assigneeId() == null ? null : access.member(row.assigneeId(), plan.getClan());
        return items.save(EventBudgetItem.builder()
                .plan(plan)
                .position(position)
                .name(row.name())
                .description(row.description())
                .quantity(row.quantity())
                .unitCost(row.unitCost())
                .plannedAmount(row.unitCost().multiply(BigDecimal.valueOf(row.quantity())))
                .assignee(assignee)
                .workState("TODO")
                .build());
    }

    private void touch(EventFinancePlan p) {
        LocalDateTime time = LocalDateTime.now(ZoneOffset.UTC);
        p.setUpdatedAt(time.equals(p.getUpdatedAt()) ? time.plusNanos(1000) : time);
    }

    private void state(String current, String... allowed) {
        if (!Set.of(allowed).contains(current)) {
            throw EventFinanceException.conflict();
        }
    }

    private void published(EventFinancePlan p) {
        if (p.getEvent().getStatus() != EventStatus.PUBLISHED) {
            throw EventFinanceException.conflict();
        }
    }

    private void occurred(LocalDateTime value) {
        if (value == null || value.isAfter(now())) {
            throw EventFinanceException.invalid();
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(DonationWindow.BUSINESS_ZONE);
    }

    private record EntrySpec(
            String kind,
            String method,
            BigDecimal amount,
            EventCashContribution cash,
            EventExpense expense,
            EventFinanceProofUpload proof,
            String reference,
            LocalDateTime occurredAt) {}
}
