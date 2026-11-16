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
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.Check;

import java.time.Instant;

@Entity
@Table(
        name = "event_finance_proof_uploads",
        uniqueConstraints =
                @UniqueConstraint(name = "uk_finance_proof_pending", columnNames = "pending_key"))
@Check(
        constraints =
                "version>=0 and size_bytes between 1 and 5242880 and target_version>=0 and state in"
                    + " ('PENDING','VERIFYING','READY','FAILED') and purpose in"
                    + " ('CASH_RECEIPT','CASH_REFUND','EXPENSE_PAYMENT','EXPENSE_RETURN')")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventFinanceProofUpload extends BaseEntity {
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
    @JoinColumn(name = "actor_id", nullable = false)
    private User actor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cash_contribution_id", nullable = true)
    private EventCashContribution cashContribution;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "expense_id", nullable = true)
    private EventExpense expense;

    @Column(nullable = false, length = 24)
    private String purpose;

    @Column(nullable = false, length = 40)
    private String mime;

    @Column(nullable = false)
    private long sizeBytes;

    @Column(nullable = false)
    private long targetVersion;

    @Column(nullable = false, length = 16)
    private String state;

    @Column(nullable = false, length = 256)
    private String pendingKey;

    @Column(length = 256)
    private String sealedKey;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column(length = 64)
    private String leaseToken;

    @Column() private Instant leaseUntil;
}
