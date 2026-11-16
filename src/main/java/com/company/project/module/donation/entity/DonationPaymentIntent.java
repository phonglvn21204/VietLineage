package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;

@Entity
@Table(name = "donation_payment_intents", uniqueConstraints = {
    @UniqueConstraint(name = "uk_donation_payment_intent_donation", columnNames = "donation_id"),
    @UniqueConstraint(name = "uk_donation_payment_intent_code", columnNames = "payment_code")
})
@Check(name = "ck_donation_payment_intent", constraints = "environment in ('SANDBOX','LIVE') "
        + "and status in ('PENDING','PAID') and length(payment_code) = 18 "
        + "and amount > 0 and amount <= 999999999999 and amount = floor(amount)")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DonationPaymentIntent extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "donation_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_payment_intent_donation"))
    private Donation donation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fund_account_version_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_payment_intent_fund_version"))
    private FundAccountVersion fundAccountVersion;

    @Column(nullable = false, length = 16, updatable = false)
    private String environment;

    @Column(name = "bank_account_xid", nullable = false, length = 128, updatable = false)
    private String bankAccountXid;

    @Column(name = "bank_code", nullable = false, length = 64, updatable = false)
    private String bankCode;

    @Column(name = "account_number", nullable = false, length = 128, updatable = false)
    private String accountNumber;

    @Column(name = "holder_name", nullable = false, length = 255, updatable = false)
    private String holderName;

    @Column(name = "payment_code", nullable = false, length = 18, updatable = false)
    private String paymentCode;

    @Column(nullable = false, columnDefinition = "numeric", updatable = false)
    private BigDecimal amount;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private LocalDateTime expiresAt;

    @Column(name = "issued_at", nullable = false, updatable = false)
    private LocalDateTime issuedAt;

    @Setter
    @Column(nullable = false, length = 16)
    private String status;
}
