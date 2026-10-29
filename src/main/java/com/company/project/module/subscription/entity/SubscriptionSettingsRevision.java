package com.company.project.module.subscription.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "subscription_settings_revisions")
@Getter
@Setter
public class SubscriptionSettingsRevision {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private long version;
    private Long actorId;
    private Instant recordedAt;
    private String reasonCode;
    @Column(length = 500)
    private String note;
    private Long sourceRevisionId;
    private int freeMaxTrees;
    private int freeMaxMembers;
    private boolean newOrdersEnabled;
    private boolean renewalsEnabled;
    private int checkoutTtlMinutes;
    private boolean retroRequestsEnabled;
}
