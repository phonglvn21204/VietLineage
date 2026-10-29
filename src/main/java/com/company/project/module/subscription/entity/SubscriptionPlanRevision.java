package com.company.project.module.subscription.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "subscription_plan_revisions")
@Getter
@Setter
public class SubscriptionPlanRevision {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long planId;
    private long version;
    private Long actorId;
    private Instant recordedAt;
    private String reasonCode;
    @Column(length = 500)
    private String note;
    private Long sourceRevisionId;
    private String name;
    @Column(length = 4000)
    private String description;
    private BigDecimal price;
    private String currency;
    private int durationDays;
    private int maxTrees;
    private int maxMembers;
    private int maxRetroRestorations;
    private boolean saleEnabled;
}
