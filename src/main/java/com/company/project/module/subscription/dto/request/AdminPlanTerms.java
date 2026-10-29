package com.company.project.module.subscription.dto.request;

import java.math.BigDecimal;

public record AdminPlanTerms(String name, String description, BigDecimal price, String currency,
        int durationDays, int maxTrees, int maxMembers, int maxRetroRestorations, boolean saleEnabled) {
}
