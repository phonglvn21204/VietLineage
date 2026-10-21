package com.company.project.module.subscription.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "subscriptions")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Subscription extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String code;

    @Column(columnDefinition = "TEXT")
    private String description;

    private BigDecimal price;

    private String currency;

    private Integer durationDays;

    @Version
    private Long version;

    @Column(nullable = false)
    @Builder.Default
    private Boolean saleEnabled = false;

    @Builder.Default
    @OneToMany(mappedBy = "subscription", fetch = FetchType.LAZY)
    private List<SubscriptionOrder> orders = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "subscription", fetch = FetchType.LAZY)
    private List<SubscriptionProperty> properties = new ArrayList<>();
}

