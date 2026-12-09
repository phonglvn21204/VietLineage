package com.company.project.module.subscription.service;

public interface SubscriptionEntitlementService {
    void requireTreeSlot(Long clanId);
    void requireMemberSlot(Long clanId);
    /** Internal calculation after the importing use case authorizes both clans and locks them. */
    int memberLimitForImport(Long clanId);
}
