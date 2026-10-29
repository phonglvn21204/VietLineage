package com.company.project.module.subscription.dto.response;

import java.time.Instant;
import java.util.List;

/**
 * Admin view of a clan's purchased entitlements and current usage. Limits come
 * from the period's order snapshot, or the FREE settings when no paid period
 * is in effect.
 */
public record AdminClanSubscriptionResponse(Long clanId, String planCode, Instant startsAt, Instant endsAt,
        Integer maxTrees, Integer maxMembers, Integer maxRetroRestorations, long usageTrees, long usageMembers,
        List<AdminOrderPeriodResponse> activeAndFuturePeriods) {
}
