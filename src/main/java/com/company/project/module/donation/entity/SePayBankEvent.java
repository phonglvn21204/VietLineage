package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;

@Entity
@Table(name = "donation_sepay_bank_events", uniqueConstraints = @UniqueConstraint(
        name = "uk_sepay_transaction", columnNames = {"environment", "bank_account_xid", "transaction_id"}))
@Check(name = "ck_sepay_bank_event", constraints = "environment in ('SANDBOX','LIVE') "
        + "and transfer_type in ('credit','debit') and status in ('RECEIVED','CONFIRMED','REVIEW_REQUIRED','IGNORED') "
        + "and amount >= 0 and amount <= 999999999999 and amount = floor(amount) and length(payload_digest) = 64")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SePayBankEvent extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private long version;

    @Column(nullable = false, length = 16, updatable = false)
    private String environment;
    @Column(nullable = false, length = 128, updatable = false)
    private String bankAccountXid;
    @Column(nullable = false, length = 128, updatable = false)
    private String transactionId;
    @Column(nullable = false, length = 64, updatable = false)
    private String gateway;
    @Column(nullable = false, length = 64, updatable = false)
    private String accountNumber;
    @Column(length = 128, updatable = false)
    private String virtualAccount;
    @Column(length = 128, updatable = false)
    private String paymentCode;
    @Column(nullable = false, length = 2000, updatable = false)
    private String content;
    @Column(nullable = false, length = 8, updatable = false)
    private String transferType;
    @Column(nullable = false, columnDefinition = "numeric", updatable = false)
    private BigDecimal amount;
    @Column(length = 128, updatable = false)
    private String referenceCode;
    @Column(nullable = false, updatable = false)
    private LocalDateTime bankOccurredAt;
    @Column(nullable = false, length = 64, updatable = false)
    private String payloadDigest;
    @Column(nullable = false, length = 32)
    private String status;
    @Column(length = 64)
    private String reason;
    private Long donationId;
    private LocalDateTime processedAt;
    private LocalDateTime lastAttemptAt;
    @Column(nullable = false)
    private int attempts;
    @Column(length = 2000)
    private String reviewReason;
    private Long reviewedById;
}
