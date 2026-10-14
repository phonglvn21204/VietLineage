package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.event.entity.Event;
import com.company.project.module.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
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
import org.hibernate.annotations.Checks;
import org.hibernate.annotations.ColumnDefault;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "donations")
@Checks({
        @Check(name = "ck_donations_version", constraints = "version >= 0"),
        @Check(name = "ck_donations_origin", constraints = "record_origin in ('LEGACY_UNRECONCILED','MVP_RECORDED')"),
        @Check(name = "ck_donations_mvp_amounts", constraints =
                "(record_origin = 'LEGACY_UNRECONCILED' and campaign_id is null and fund_account_version_id is null "
                + "and confirmed_amount is null and refunded_amount is null and reserved_refund_amount is null "
                + "and allocated_amount is null) or "
                + "(record_origin = 'MVP_RECORDED' and campaign_id is not null and fund_account_version_id is not null "
                + "and currency is not null and currency = 'VND' and status is not null "
                + "and amount > 0 and amount <= 999999999999 and amount = floor(amount) "
                + "and confirmed_amount is not null and refunded_amount is not null "
                + "and reserved_refund_amount is not null and allocated_amount is not null "
                + "and confirmed_amount between 0 and 999999999999 and confirmed_amount = floor(confirmed_amount) "
                + "and refunded_amount >= 0 and refunded_amount = floor(refunded_amount) "
                + "and reserved_refund_amount >= 0 and reserved_refund_amount = floor(reserved_refund_amount) "
                + "and allocated_amount >= 0 and allocated_amount = floor(allocated_amount) "
                + "and refunded_amount + reserved_refund_amount + allocated_amount <= confirmed_amount "
                + "and ((status in ('PENDING','FAILED') and confirmed_amount = 0) "
                + "or (status = 'SUCCESS' and confirmed_amount > 0 and refunded_amount < confirmed_amount) "
                + "or (status = 'REFUNDED' and confirmed_amount > 0 and refunded_amount = confirmed_amount)))")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Donation extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    @Builder.Default
    private long version = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "record_origin", nullable = false, length = 32)
    @ColumnDefault("'LEGACY_UNRECONCILED'")
    @Builder.Default
    private DonationRecordOrigin recordOrigin = DonationRecordOrigin.LEGACY_UNRECONCILED;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "campaign_id", foreignKey = @ForeignKey(name = "fk_donation_campaign"))
    private DonationCampaign campaign;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fund_account_version_id", foreignKey = @ForeignKey(name = "fk_donation_fund_version"))
    private FundAccountVersion fundAccountVersion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "donor_id", nullable = false)
    private User donor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id")
    private Event event;

    @Column(nullable = false, columnDefinition = "numeric", updatable = false)
    private BigDecimal amount;

    @Column(name = "confirmed_amount", columnDefinition = "numeric")
    private BigDecimal confirmedAmount;

    @Column(name = "refunded_amount", columnDefinition = "numeric")
    private BigDecimal refundedAmount;

    @Column(name = "reserved_refund_amount", columnDefinition = "numeric")
    private BigDecimal reservedRefundAmount;

    @Column(name = "allocated_amount", columnDefinition = "numeric")
    private BigDecimal allocatedAmount;

    private String currency;

    private String message;

    @Enumerated(EnumType.STRING)
    private DonationStatus status;

    private LocalDateTime donatedAt;
}

