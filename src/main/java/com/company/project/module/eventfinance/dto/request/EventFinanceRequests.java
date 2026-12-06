package com.company.project.module.eventfinance.dto.request;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class EventFinanceRequests {
    private EventFinanceRequests() {}

    public record BudgetItem(
            String name, String description, long quantity, BigDecimal unitCost, Long assigneeId) {}

    public record Plan(
            Long expectedVersion,
            String name,
            String purpose,
            String environment,
            List<BudgetItem> items) {}

    public record BudgetRevisionItem(Long id, long quantity, BigDecimal unitCost) {}

    public record BudgetRevision(
            long expectedVersion,
            String reason,
            List<BudgetRevisionItem> items,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<BudgetItem> newItems) {}

    public record CollectionDeadline(long expectedVersion, String reason, LocalDateTime closesAt) {}

    public record Cash(
            long expectedVersion,
            Long donorId,
            Long collectedById,
            String receiptNumber,
            BigDecimal amount,
            LocalDateTime receivedAt,
            String note) {}

    public record Expense(
            long expectedVersion,
            Long budgetItemId,
            String description,
            String payee,
            String method,
            BigDecimal amount) {}

    public record Action(
            long expectedVersion,
            String action,
            String reason,
            Long proofId,
            BigDecimal amount,
            String reference,
            LocalDateTime occurredAt) {}

    public record Proof(
            long expectedVersion,
            String purpose,
            Long cashContributionId,
            Long expenseId,
            String mime,
            long sizeBytes) {}

    public record Progress(long expectedVersion, String workState) {}
}
