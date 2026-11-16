package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;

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
        name = "donation_sandbox_refunds",
        uniqueConstraints = {
            @UniqueConstraint(name = "uk_sandbox_refund_code", columnNames = "transfer_code"),
            @UniqueConstraint(
                    name = "uk_sandbox_refund_command",
                    columnNames = {"actor_id", "idempotency_key"})
        })
@Check(
        name = "ck_sandbox_refund",
        constraints =
                "amount > 0 and amount <= 999999999999 and amount=floor(amount) and version >= 0"
                    + " and status in ('SUBMITTING','SUBMITTED','UNKNOWN','CONFIRMED') and"
                    + " expires_at > issued_at")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DonationSandboxRefund extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version private long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "refund_request_id", nullable = false, updatable = false)
    private DonationRefundRequest request;

    @Column(nullable = false, updatable = false)
    private Long actorId;

    @Column(nullable = false, length = 128, updatable = false)
    private String idempotencyKey;

    @Column(nullable = false, length = 64, updatable = false)
    private String requestDigest;

    @Column(nullable = false, length = 18, updatable = false)
    private String transferCode;

    @Column(nullable = false, length = 128, updatable = false)
    private String bankAccountXid;

    @Column(nullable = false, length = 64, updatable = false)
    private String accountNumber;

    @Column(nullable = false, columnDefinition = "numeric", updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private LocalDateTime issuedAt;

    @Column(nullable = false, updatable = false)
    private LocalDateTime expiresAt;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(length = 128)
    private String providerTransactionId;
}
