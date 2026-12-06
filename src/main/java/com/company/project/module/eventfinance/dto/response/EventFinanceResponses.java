package com.company.project.module.eventfinance.dto.response;

import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

public final class EventFinanceResponses {
    private EventFinanceResponses() {}

    public record Command(String resourceType, Long resourceId, long resultVersion, String state) {}

    public record BudgetItem(
            Long id,
            long version,
            int position,
            String name,
            String description,
            long quantity,
            BigDecimal unitCost,
            BigDecimal plannedAmount,
            Long assigneeId,
            String assigneeName,
            String workState) {}

    public record Plan(
            Long id,
            Long clanId,
            Long eventId,
            long version,
            String name,
            String purpose,
            String environment,
            String state,
            int budgetRevision,
            BigDecimal budgetTotal,
            Long createdById,
            Long approvedById,
            LocalDateTime approvedAt,
            Long settledById,
            LocalDateTime settledAt,
            List<BudgetItem> items,
            LocalDateTime collectionClosesAt,
            LocalDateTime effectiveCollectionClosesAt,
            LocalDateTime collectionClosedAt,
            String collectionCloseMode) {}

    public record BudgetItemChange(Long id, String name,
            long oldQuantity, long newQuantity, BigDecimal oldUnitCost, BigDecimal newUnitCost,
            BigDecimal oldPlannedAmount, BigDecimal newPlannedAmount) {}

    public record BudgetChange(int oldRevision, int newRevision, BigDecimal oldTotal,
            BigDecimal newTotal, List<BudgetItemChange> items) {}

    public record Cash(
            Long id,
            long version,
            Long planId,
            String method,
            String source,
            String state,
            Long donorId,
            String donorName,
            Long collectedById,
            String collectedByName,
            Long recordedById,
            String recordedByName,
            Long confirmedById,
            String receiptNumber,
            BigDecimal amount,
            BigDecimal refundedAmount,
            LocalDateTime receivedAt,
            LocalDateTime confirmedAt,
            String note,
            String decisionReason,
            List<Long> proofIds) {}

    public record Expense(
            Long id,
            long version,
            Long planId,
            Long budgetItemId,
            String description,
            String payee,
            String method,
            String source,
            String state,
            BigDecimal amount,
            BigDecimal returnedAmount,
            Long createdById,
            Long approvedById,
            Long paidById,
            LocalDateTime approvedAt,
            LocalDateTime paidAt,
            String paymentReference,
            String decisionReason,
            List<Long> proofIds) {}

    public record Proof(
            Long id,
            long version,
            Long planId,
            String purpose,
            Long cashContributionId,
            Long expenseId,
            String mime,
            long sizeBytes,
            String state,
            Instant expiresAt) {}

    public record Upload(Proof proof, PrivateMediaFileResponse upload) {}

    public record Entry(
            Long id,
            Long planId,
            String kind,
            String method,
            String source,
            BigDecimal amount,
            Long cashContributionId,
            Long expenseId,
            Long proofId,
            Long actorId,
            String actorName,
            String reference,
            String reason,
            LocalDateTime occurredAt,
            LocalDateTime recordedAt) {}

    public record Audit(
            Long id,
            Long actorId,
            String actorName,
            String operation,
            String reason,
            Command result,
            LocalDateTime recordedAt, BudgetChange budgetChange) {}

    public record Contribution(
            String resourceType,
            Long id,
            Long campaignId,
            Long donorId,
            String donorName,
            String method,
            String source,
            String state,
            BigDecimal declaredAmount,
            BigDecimal confirmedAmount,
            BigDecimal refundedAmount,
            Long recordedById,
            String recordedByName,
            LocalDateTime recordedAt) {}

    public record SourceTotals(
            BigDecimal received,
            BigDecimal refunded,
            BigDecimal refundReserved,
            BigDecimal spent,
            BigDecimal returned,
            BigDecimal expenseReserved,
            BigDecimal allocationIn,
            BigDecimal allocationOut,
            BigDecimal balance,
            BigDecimal available) {}

    public record BudgetResult(
            Long id,
            String name,
            String workState,
            BigDecimal plannedAmount,
            BigDecimal actualExpense,
            BigDecimal reservedExpense,
            BigDecimal remainingBudget) {}

    public record Report(
            Long planId,
            Long eventId,
            String eventName,
            String environment,
            String state,
            int budgetRevision,
            BigDecimal budgetTotal,
            SourceTotals bank,
            SourceTotals cash,
            BigDecimal totalReceived,
            BigDecimal totalRefunded,
            BigDecimal totalSpent,
            BigDecimal totalReturned,
            BigDecimal balance,
            BigDecimal available,
            List<BudgetResult> budgetItems,
            LocalDateTime reportedAt,
            String basis) {}
}
