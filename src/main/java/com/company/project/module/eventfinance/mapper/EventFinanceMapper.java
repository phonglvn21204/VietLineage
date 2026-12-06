package com.company.project.module.eventfinance.mapper;

import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;
import com.company.project.module.eventfinance.entity.EventBudgetItem;
import com.company.project.module.eventfinance.entity.EventCashContribution;
import com.company.project.module.eventfinance.entity.EventExpense;
import com.company.project.module.eventfinance.entity.EventFinanceEntry;
import com.company.project.module.eventfinance.entity.EventFinancePlan;
import com.company.project.module.eventfinance.entity.EventFinanceProofUpload;
import com.company.project.module.eventfinance.repository.EventFinanceProofUploadRepository;
import com.company.project.module.eventfinance.support.EventCollectionWindow;
import com.company.project.module.user.entity.User;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class EventFinanceMapper {
    private final EventFinanceProofUploadRepository proofs;

    public EventFinanceResponses.Plan plan(EventFinancePlan p, List<EventBudgetItem> items) {
        return new EventFinanceResponses.Plan(
                p.getId(),
                p.getClan().getId(),
                p.getEvent().getId(),
                p.getVersion(),
                p.getName(),
                p.getPurpose(),
                p.getEnvironment(),
                p.getState(),
                p.getBudgetRevision(),
                p.getBudgetTotal(),
                id(p.getCreatedBy()),
                id(p.getApprovedBy()),
                p.getApprovedAt(),
                id(p.getSettledBy()),
                p.getSettledAt(),
                items.stream().map(this::item).toList(),
                p.getCollectionClosesAt(),
                EventCollectionWindow.cutoff(p),
                p.getCollectionClosedAt(),
                p.getCollectionCloseMode());
    }

    public EventFinanceResponses.BudgetItem item(EventBudgetItem i) {
        return new EventFinanceResponses.BudgetItem(
                i.getId(),
                i.getVersion(),
                i.getPosition(),
                i.getName(),
                i.getDescription(),
                i.getQuantity(),
                i.getUnitCost(),
                i.getPlannedAmount(),
                id(i.getAssignee()),
                name(i.getAssignee()),
                i.getWorkState());
    }

    public EventFinanceResponses.Cash cash(EventCashContribution c) {
        return new EventFinanceResponses.Cash(
                c.getId(),
                c.getVersion(),
                c.getPlan().getId(),
                "CASH",
                "OWNER_ATTESTED",
                c.getState(),
                id(c.getDonor()),
                name(c.getDonor()),
                id(c.getCollectedBy()),
                name(c.getCollectedBy()),
                id(c.getRecordedBy()),
                name(c.getRecordedBy()),
                id(c.getConfirmedBy()),
                c.getReceiptNumber(),
                c.getAmount(),
                c.getRefundedAmount(),
                c.getReceivedAt(),
                c.getConfirmedAt(),
                c.getNote(),
                c.getDecisionReason(),
                proofs.cashProofIds(c.getId()));
    }

    public EventFinanceResponses.Expense expense(EventExpense e, boolean owner) {
        return new EventFinanceResponses.Expense(
                e.getId(),
                e.getVersion(),
                e.getPlan().getId(),
                e.getBudgetItem().getId(),
                e.getDescription(),
                owner ? e.getPayee() : null,
                e.getMethod(),
                "OWNER_ATTESTED",
                e.getState(),
                e.getAmount(),
                e.getReturnedAmount(),
                id(e.getCreatedBy()),
                id(e.getApprovedBy()),
                id(e.getPaidBy()),
                e.getApprovedAt(),
                e.getPaidAt(),
                owner ? e.getPaymentReference() : null,
                owner ? e.getDecisionReason() : null,
                owner ? proofs.expenseProofIds(e.getId()) : List.of());
    }

    public EventFinanceResponses.Proof proof(EventFinanceProofUpload p) {
        return new EventFinanceResponses.Proof(
                p.getId(),
                p.getVersion(),
                p.getPlan().getId(),
                p.getPurpose(),
                p.getCashContribution() == null ? null : p.getCashContribution().getId(),
                p.getExpense() == null ? null : p.getExpense().getId(),
                p.getMime(),
                p.getSizeBytes(),
                p.getState(),
                p.getExpiresAt());
    }

    public EventFinanceResponses.Entry entry(EventFinanceEntry e) {
        return new EventFinanceResponses.Entry(
                e.getId(),
                e.getPlan().getId(),
                e.getKind(),
                e.getMethod(),
                "OWNER_ATTESTED",
                e.getAmount(),
                e.getCashContribution() == null ? null : e.getCashContribution().getId(),
                e.getExpense() == null ? null : e.getExpense().getId(),
                e.getProof().getId(),
                id(e.getActor()),
                name(e.getActor()),
                e.getReferenceValue(),
                e.getReason(),
                e.getOccurredAt(),
                e.getCreatedAt());
    }

    private Long id(User u) {
        return u == null ? null : u.getId();
    }

    private String name(User u) {
        return u == null ? null : u.getFullName();
    }
}
