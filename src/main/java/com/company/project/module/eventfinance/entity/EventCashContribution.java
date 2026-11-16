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
@Table(
        name = "event_cash_contributions",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_finance_cash_receipt",
                        columnNames = {"clan_id", "receipt_number"}))
@Check(
        constraints =
                "version>=0 and amount>0 and amount<=999999999999 and amount=floor(amount) and"
                    + " refunded_amount>=0 and refunded_amount<=amount and"
                    + " refunded_amount=floor(refunded_amount) and state in"
                    + " ('PENDING','CONFIRMED','REJECTED')")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventCashContribution extends BaseEntity {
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
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "donor_id", nullable = false)
    private User donor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "collected_by_id", nullable = false)
    private User collectedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recorded_by_id", nullable = false)
    private User recordedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "confirmed_by_id", nullable = true)
    private User confirmedBy;

    @Column(nullable = false, length = 128)
    private String receiptNumber;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal amount;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal refundedAmount;

    @Column(nullable = false, length = 24)
    private String state;

    @Column(nullable = false, length = 2000)
    private String note;

    @Column(length = 2000)
    private String decisionReason;

    @Column(nullable = false)
    private LocalDateTime receivedAt;

    @Column() private LocalDateTime confirmedAt;
}
