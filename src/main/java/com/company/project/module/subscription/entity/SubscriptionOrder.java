package com.company.project.module.subscription.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.subscription.enums.SubscriptionStatus;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.Instant;

@Entity
@Table(name = "subscription_orders")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionOrder extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "buyer_id", nullable = false)
    private User buyer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subscription_id", nullable = false)
    private Subscription subscription;

    @Column(nullable = false, unique = true)
    private String orderCode;

    private BigDecimal amount;

    private String currency;

    @Enumerated(EnumType.STRING)
    private SubscriptionStatus status;

    private LocalDateTime startedAt;

    private LocalDateTime expiredAt;

    /** Null for old orders whose clan cannot be inferred from buyer alone. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id")
    private Clan clan;

    @Version
    private Long version;

    @Enumerated(EnumType.STRING)
    private SubscriptionOrderState orderState;

    private String idempotencyKey;
    private String requestDigest;
    private Long planVersion;
    private String planCodeSnapshot;
    private Integer durationDaysSnapshot;
    private Integer maxTreesSnapshot;
    private Integer maxMembersSnapshot;
    @Builder.Default
    private Integer maxRetroRestorationsSnapshot = 0;
    private String planNameSnapshot;
    private Long settingsVersion;
    private Instant checkoutCreatedAt;
    private Instant paymentExpiresAt;
    private String providerTransactionNo;
    private String paymentProvider;
    private String paymentEnvironment;
    private String paymentBankAccountXid;
    private String paymentBankCode;
    private String paymentAccountNumber;
    private String paymentVirtualAccount;
    private String paymentHolderName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "restoration_period_id")
    private ClanSubscriptionPeriod restorationPeriod;

    public boolean isSePay() {
        return "SEPAY".equals(paymentProvider);
    }
}

