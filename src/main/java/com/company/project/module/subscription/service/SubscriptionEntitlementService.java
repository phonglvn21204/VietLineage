package com.company.project.module.subscription.service;

public interface SubscriptionEntitlementService {
    void requireTreeSlot(Long clanId);
    void requireMemberSlot(Long clanId);
}
