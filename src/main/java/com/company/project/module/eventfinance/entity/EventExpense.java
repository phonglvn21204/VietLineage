package com.company.project.module.eventfinance.entity;

import com.company.project.common.entity.BaseEntity;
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
import jakarta.persistence.Version;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.Check;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "event_expenses")
@Check(
        constraints =
                "version>=0 and amount>0 and amount<=999999999999 and amount=floor(amount) and"
                    + " returned_amount>=0 and returned_amount<=amount and"
                    + " returned_amount=floor(returned_amount) and method in"
                    + " ('BANK_TRANSFER','CASH') and state in"
                    + " ('DRAFT','SUBMITTED','APPROVED','PAID','REJECTED','CANCELLED')")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventExpense extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @Builder.Default
    private long version = 0;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id", nullable = false)
    private EventFinancePlan plan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "budget_item_id", nullable = false)
    private EventBudgetItem budgetItem;

    @Column(nullable = false, length = 2000)
    private String description;

    @Column(nullable = false, length = 255)
    private String payee;

    @Column(nullable = false, length = 24)
    private String method;

    @Column(nullable = false, length = 24)
    private String state;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal amount;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal returnedAmount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id", nullable = false)
    private User createdBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by_id", nullable = true)
    private User approvedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paid_by_id", nullable = true)
    private User paidBy;

    @Column() private LocalDateTime approvedAt;

    @Column() private LocalDateTime paidAt;

    @Column(length = 128)
    private String paymentReference;

    @Column(length = 2000)
    private String decisionReason;
}
