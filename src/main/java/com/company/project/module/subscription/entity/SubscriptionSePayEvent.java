package com.company.project.module.subscription.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "subscription_sepay_events", uniqueConstraints = @UniqueConstraint(
        name = "uk_subscription_sepay_transaction", columnNames = {"environment", "bank_account_xid", "transaction_id"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionSePayEvent extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 16)
    private String environment;
    @Column(nullable = false, length = 128)
    private String bankAccountXid;
    @Column(nullable = false, length = 128)
    private String transactionId;
    @Column(nullable = false, length = 64)
    private String accountNumber;
    @Column(length = 128)
    private String virtualAccount;
    @Column(length = 128)
    private String paymentCode;
    @Column(nullable = false, length = 2000)
    private String content;
    @Column(nullable = false, length = 8)
    private String transferType;
    @Column(nullable = false)
    private BigDecimal amount;
    @Column(nullable = false)
    private Instant bankOccurredAt;
    @Column(nullable = false, length = 64)
    private String payloadDigest;
    @Column(nullable = false, length = 16)
    private String state;
    @Column(length = 80)
    private String reason;
    private Long orderId;
    private Instant lastAttemptAt;
    private Instant processedAt;
}
