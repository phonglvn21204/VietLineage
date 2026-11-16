package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.user.entity.User;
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
import org.hibernate.annotations.Check;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(name = "donation_bank_transactions", uniqueConstraints = {
    @UniqueConstraint(name = "uk_donation_bank_transaction", columnNames = {"account_identity_id", "direction", "reference_namespace", "reference_scope", "reference_value"})
})
@Immutable
@Check(name = "ck_donation_bank_transaction", constraints = "direction in ('IN','OUT') and amount > 0 "
        + "and amount <= 999999999999 and amount = floor(amount) and length(reference_value) > 0 "
        + "and length(reference_namespace) > 0 and length(reference_scope) > 0 "
        + "and ((source = 'MANUAL' and recorded_by_id is not null and provider_event_id is null) or "
        + "(source = 'SEPAY' and recorded_by_id is null and provider_event_id is not null and direction = 'IN') or "
        + "(source = 'SEPAY_SANDBOX' and recorded_by_id is null and provider_event_id is not null and direction = 'OUT'))")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DonationBankTransaction extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "donation_id", nullable = false, foreignKey = @ForeignKey(name = "fk_bank_donation"))
    private Donation donation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_identity_id", nullable = false, foreignKey = @ForeignKey(name = "fk_bank_account"))
    private FundAccountIdentity accountIdentity;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recorded_by_id", foreignKey = @ForeignKey(name = "fk_bank_actor"))
    private User recordedBy;

    @Builder.Default
    @Column(nullable = false, length = 16)
    @ColumnDefault("'MANUAL'")
    private String source = "MANUAL";

    @Column(name = "provider_event_id")
    private Long providerEventId;

    @Column(nullable = false, length = 3)
    private String direction;

    @Column(nullable = false, length = 64)
    private String referenceNamespace;

    @Column(nullable = false, length = 128)
    private String referenceScope;

    @Column(nullable = false, length = 128)
    private String referenceValue;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal amount;

    @Column(nullable = false)
    private LocalDateTime bankOccurredAt;

}
