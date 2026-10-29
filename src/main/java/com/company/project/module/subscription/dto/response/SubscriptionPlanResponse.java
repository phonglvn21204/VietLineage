package com.company.project.module.subscription.dto.response;

import java.math.BigDecimal;

public record SubscriptionPlanResponse(Long id, String code, String name, String description,
                                       BigDecimal price, String currency, int durationDays,
                                       int maxTrees, int maxMembers, int maxRetroRestorations, long version) {
}
