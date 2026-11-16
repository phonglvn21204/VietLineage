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

/** Sender account is a local test note, never verified or transmitted as a payer identity. */
@Entity
@Table(name = "donation_sandbox_payments", uniqueConstraints = {
    @UniqueConstraint(name = "uk_sandbox_payment_donation", columnNames = "donation_id"),
    @UniqueConstraint(name = "uk_sandbox_payment_command", columnNames = {"actor_id", "idempotency_key"})
})
@Check(name = "ck_sandbox_payment", constraints = "environment='SANDBOX' and version >= 0 "
        + "and status in ('SUBMITTING','SUBMITTED','UNKNOWN') "
        + "and amount > 0 and amount <= 999999999999 and amount=floor(amount) and expires_at > issued_at")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DonationSandboxPayment extends BaseEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Version private long version;
    @Column(nullable = false, updatable = false) private Long donationId;
    @Column(nullable = false, updatable = false) private Long intentId;
    @Column(nullable = false, updatable = false) private Long actorId;
    @Column(nullable = false, length = 128, updatable = false) private String idempotencyKey;
    @Column(nullable = false, length = 64, updatable = false) private String requestDigest;
    @Column(nullable = false, length = 16, updatable = false) private String environment;
    @Column(nullable = false, length = 32, updatable = false) private String senderAccountNumber;
    @Column(nullable = false, length = 128, updatable = false) private String bankAccountXid;
    @Column(nullable = false, length = 128, updatable = false) private String accountNumber;
    @Column(nullable = false, length = 18, updatable = false) private String paymentCode;
    @Column(nullable = false, columnDefinition = "numeric", updatable = false) private BigDecimal amount;
    @Column(nullable = false, updatable = false) private LocalDateTime issuedAt;
    @Column(nullable = false, updatable = false) private LocalDateTime expiresAt;
    @Column(nullable = false, length = 16) private String status;
    @Column(length = 128) private String providerTransactionId;
}
