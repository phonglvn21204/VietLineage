package com.company.project.module.subscription.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "subscription_settings")
@Getter
@Setter
public class SubscriptionSettings extends BaseEntity {
    @Id
    private Long id;
    @Version
    private Long version;
    private int freeMaxTrees;
    private int freeMaxMembers;
    private boolean newOrdersEnabled;
    private boolean renewalsEnabled;
    private int checkoutTtlMinutes;
    private boolean retroRequestsEnabled;
}
