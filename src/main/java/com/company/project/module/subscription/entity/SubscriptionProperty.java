package com.company.project.module.subscription.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "subscription_properties")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class SubscriptionProperty extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subscription_id", nullable = false)
    private Subscription subscription;

    @Column(nullable = false)
    private String propertyKey;

    @Column(columnDefinition = "TEXT")
    private String propertyValue;

    private String description;
}

