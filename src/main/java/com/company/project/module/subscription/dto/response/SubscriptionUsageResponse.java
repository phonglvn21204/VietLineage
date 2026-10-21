package com.company.project.module.subscription.dto.response;

public record SubscriptionUsageResponse(ClanSubscriptionResponse subscription,
                                        long treeCount, long memberCount,
                                        boolean treesExceeded, boolean membersExceeded) {
}
