package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.notification.entity.Notification;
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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.Immutable;

@Entity
@Table(name = "donation_notices", uniqueConstraints = {
    @UniqueConstraint(name = "uk_donation_notice_source", columnNames = {"source_key", "recipient_id"}),
    @UniqueConstraint(name = "uk_donation_notice_entry", columnNames = {"entry_id", "recipient_id"}),
    @UniqueConstraint(name = "uk_donation_notice_notification", columnNames = {"notification_id"})
})
@Check(name = "ck_donation_notice", constraints = "length(source_key) > 0 and length(kind) > 0")
@Immutable
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DonationNotice extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "donation_id", foreignKey = @ForeignKey(name = "fk_donation_notice_donation"))
    private Donation donation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "campaign_id", foreignKey = @ForeignKey(name = "fk_donation_notice_campaign"))
    private DonationCampaign campaign;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "entry_id", foreignKey = @ForeignKey(name = "fk_donation_notice_entry"))
    private DonationFinancialEntry entry;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recipient_id", nullable = false, foreignKey = @ForeignKey(name = "fk_donation_notice_recipient"))
    private User recipient;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "notification_id", nullable = false, foreignKey = @ForeignKey(name = "fk_donation_notice_notification"))
    private Notification notification;

    @Column(nullable = false, length = 80)
    private String sourceKey;

    @Column(nullable = false, length = 32)
    private String kind;

    @Column(nullable = false)
    private boolean ownerOnly;
}
