package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.enums.DonationCampaignStatus;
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
import jakarta.persistence.UniqueConstraint;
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
@Table(name = "donation_campaigns", uniqueConstraints = {
        @UniqueConstraint(name = "uk_donation_campaign_scope", columnNames = {"id", "clan_id"}),
        @UniqueConstraint(name = "uk_donation_campaign_snapshot",
                columnNames = {"id", "clan_id", "fund_account_version_id"})
})
@Checks({
        @Check(name = "ck_donation_campaign", constraints = "version >= 0 and currency = 'VND' "
                + "and length(trim(name)) > 0 and status in ('DRAFT','OPEN','CLOSED','CANCELLED') "
                + "and (target_amount is null or (target_amount > 0 and target_amount = floor(target_amount) "
                + "and target_amount - target_amount = 0)) "
                + "and (closes_at is null or (opens_at is not null and closes_at > opens_at))"),
        @Check(name = "ck_donation_campaign_open", constraints = "status <> 'OPEN' or "
                + "(fund_account_version_id is not null and opens_at is not null "
                + "and purpose is not null and length(trim(purpose)) > 0 "
                + "and cancellation_rules is not null and length(trim(cancellation_rules)) > 0 "
                + "and support_contact is not null and length(trim(support_contact)) > 0)"),
        @Check(name = "ck_donation_campaign_audit", constraints =
                "((opened_at is null and opened_by_id is null) or (opened_at is not null and opened_by_id is not null)) "
                + "and ((closed_at is null and closed_by_id is null) or "
                + "(closed_at is not null and opened_at is not null and "
                + "((closed_by_id is not null and auto_closed_cutoff is null) "
                + "or (closed_by_id is null and auto_closed_cutoff is not null and auto_closed_cutoff <= closed_at)))) "
                + "and ((status = 'DRAFT' and opened_at is null and closed_at is null "
                + "and cancelled_at is null and cancelled_by_id is null and cancel_reason is null) "
                + "or (status = 'OPEN' and opened_at is not null and closed_at is null "
                + "and cancelled_at is null and cancelled_by_id is null and cancel_reason is null) "
                + "or (status = 'CLOSED' and opened_at is not null and closed_at is not null "
                + "and cancelled_at is null and cancelled_by_id is null and cancel_reason is null) "
                + "or (status = 'CANCELLED' and cancelled_at is not null and cancelled_by_id is not null "
                + "and cancel_reason is not null and length(trim(cancel_reason)) > 0))"),
        @Check(name = "ck_campaign_auto_close_time", constraints = "auto_closed_cutoff is null or "
                + "(closed_at is not null and auto_closed_cutoff <= closed_at "
                + "and status in ('CLOSED','CANCELLED') and closed_by_id is null)")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DonationCampaign extends BaseEntity {
    private Long financePlanId;
    private Integer financeBudgetRevision;
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    @Builder.Default
    private long version = 0;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_campaign_clan"))
    private Clan clan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id", foreignKey = @ForeignKey(name = "fk_campaign_event"))
    private Event event;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fund_account_version_id", foreignKey = @ForeignKey(name = "fk_campaign_fund_version"))
    private FundAccountVersion fundAccountVersion;

    @Column(nullable = false)
    private String name;

    @Column(length = 2000)
    private String purpose;

    @Column(name = "cancellation_rules", length = 2000)
    private String cancellationRules;

    @Column(name = "support_contact", length = 500)
    private String supportContact;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @ColumnDefault("'DRAFT'")
    @Builder.Default
    private DonationCampaignStatus status = DonationCampaignStatus.DRAFT;

    @Column(nullable = false, length = 3)
    @ColumnDefault("'VND'")
    @Builder.Default
    private String currency = "VND";

    @Column(name = "target_amount", columnDefinition = "numeric")
    private BigDecimal targetAmount;

    private LocalDateTime opensAt;
    private LocalDateTime closesAt;

    private LocalDateTime openedAt;
    private LocalDateTime closedAt;

    /** Original cutoff used for processing late bank reports after an automatic closure. */
    private LocalDateTime autoClosedCutoff;
    private LocalDateTime cancelledAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "opened_by_id", foreignKey = @ForeignKey(name = "fk_campaign_open_actor"))
    private User openedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "closed_by_id", foreignKey = @ForeignKey(name = "fk_campaign_close_actor"))
    private User closedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cancelled_by_id", foreignKey = @ForeignKey(name = "fk_campaign_cancel_actor"))
    private User cancelledBy;

    @Column(name = "cancel_reason", length = 2000)
    private String cancelReason;
}
