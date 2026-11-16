package com.company.project.module.eventfinance.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.user.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.Check;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "event_finance_entries",
        uniqueConstraints = {
            @UniqueConstraint(name = "uk_finance_entry_proof", columnNames = "proof_id"),
            @UniqueConstraint(name = "uk_finance_entry_command", columnNames = "command_id"),
            @UniqueConstraint(
                    name = "uk_finance_entry_reference",
                    columnNames = {"clan_id", "method", "reference_value"})
        })
@Check(
        constraints =
                "amount>0 and amount<=999999999999 and amount=floor(amount) and kind in"
                    + " ('CASH_RECEIPT','CASH_REFUND','EXPENSE_PAYMENT','EXPENSE_RETURN') and"
                    + " method in ('BANK_TRANSFER','CASH')")
@Getter
@Immutable
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventFinanceEntry extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id", nullable = false)
    private EventFinancePlan plan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "command_id", nullable = false)
    private EventFinanceCommand command;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "proof_id", nullable = false)
    private EventFinanceProofUpload proof;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", nullable = false)
    private User actor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cash_contribution_id", nullable = true)
    private EventCashContribution cashContribution;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "expense_id", nullable = true)
    private EventExpense expense;

    @Column(nullable = false, length = 24)
    private String kind;

    @Column(nullable = false, length = 24)
    private String method;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal amount;

    @Column(nullable = false, length = 128)
    private String referenceValue;

    @Column(nullable = false, length = 2000)
    private String reason;

    @Column(nullable = false)
    private LocalDateTime occurredAt;
}
