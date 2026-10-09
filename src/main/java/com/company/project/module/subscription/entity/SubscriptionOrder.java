package com.company.project.module.subscription.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.subscription.enums.SubscriptionStatus;
import com.company.project.module.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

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
}

