package com.company.project.module.subscription.dto.response;

import com.company.project.module.restoration.dto.response.RestorationUsageResponse;

public record SubscriptionUsageResponse(ClanSubscriptionResponse subscription,
                                        long treeCount, long memberCount,
                                        boolean treesExceeded, boolean membersExceeded, RestorationUsageResponse retro) {
}
