package com.company.project.module.subscription.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.subscription.enums.PaymentEventResult;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "subscription_payment_events")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionPaymentEvent extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private SubscriptionOrder order;

    @Column(nullable = false, unique = true, length = 64)
    private String eventDigest;

    @Column(length = 32)
    private String transactionNo;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(nullable = false, length = 2)
    private String responseCode;

    @Column(nullable = false, length = 2)
    private String transactionStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentEventResult result;

    @Column(length = 80)
    private String reviewReason;
}
