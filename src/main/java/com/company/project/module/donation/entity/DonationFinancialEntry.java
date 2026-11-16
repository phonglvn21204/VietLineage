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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(name = "donation_financial_entries", uniqueConstraints = {
    @UniqueConstraint(name = "uk_donation_journal_version", columnNames = {"donation_id", "result_version"}),
    @UniqueConstraint(name = "uk_donation_consumed_proof", columnNames = {"proof_id"})
})
@Immutable
@Check(name = "ck_donation_financial_entry", constraints = "result_version >= 0 and length(kind) > 0 "
        + "and ((bank_transaction_id is null and bank_direction is null) or "
        + "(bank_transaction_id is not null and bank_direction in ('IN','OUT'))) "
        + "and ((source = 'MANUAL' and actor_id is not null and provider_event_id is null "
        + "and kind not in ('SEPAY_RECEIPT','SANDBOX_REFUND')) or "
        + "(source = 'SEPAY' and actor_id is null and provider_event_id is not null "
        + "and kind = 'SEPAY_RECEIPT' and proof_id is null and bank_direction = 'IN' "
        + "and bank_transaction_id is not null and self_reviewed = false) or "
        + "(source='SEPAY_SANDBOX' and actor_id is null and provider_event_id is not null and kind='SANDBOX_REFUND' "
        + "and proof_id is null and bank_direction='OUT' and bank_transaction_id is not null "
        + "and refund_request_id is not null and self_reviewed=false))")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DonationFinancialEntry extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "donation_id", nullable = false, foreignKey = @ForeignKey(name = "fk_entry_donation"))
    private Donation donation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", foreignKey = @ForeignKey(name = "fk_entry_actor"))
    private User actor;

    @Builder.Default
    @Column(nullable = false, length = 16)
    @ColumnDefault("'MANUAL'")
    private String source = "MANUAL";

    @Column(name = "provider_event_id")
    private Long providerEventId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bank_transaction_id", nullable = true, foreignKey = @ForeignKey(name = "fk_entry_bank"))
    private DonationBankTransaction bankTransaction;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "proof_id", nullable = true, foreignKey = @ForeignKey(name = "fk_entry_proof"))
    private DonationProof proof;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "refund_request_id", nullable = true, foreignKey = @ForeignKey(name = "fk_entry_refund"))
    private DonationRefundRequest refundRequest;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_campaign_id", nullable = true, foreignKey = @ForeignKey(name = "fk_entry_campaign"))
    private DonationCampaign targetCampaign;

    @Column(nullable = false, length = 32)
    private String kind;

    @Column(nullable = false)
    private long resultVersion;

    @Column(nullable = false)
    private boolean selfReviewed;

    @Column(columnDefinition = "numeric")
    private BigDecimal amount;

    @Column(columnDefinition = "numeric")
    private BigDecimal previousAmount;

    @Column(length = 2000)
    private String reason;

    @Column(length = 64)
    private String referenceDigest;

    @Column(length = 3)
    private String bankDirection;

    @Column(length = 32)
    private String proofPurpose;

    @Column(length = 32)
    private String issueState;

    @Column(name = "parent_entry_id")
    private Long parentEntryId;

    @Column(name = "source_campaign_version")
    private Long sourceCampaignVersion;

    @Column(name = "target_campaign_version")
    private Long targetCampaignVersion;

}
