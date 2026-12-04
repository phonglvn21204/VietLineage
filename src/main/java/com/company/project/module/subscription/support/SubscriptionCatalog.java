package com.company.project.module.subscription.support;

import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionProperty;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.model.PlanBenefits;
import com.company.project.module.subscription.repository.SubscriptionPropertyRepository;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SubscriptionCatalog {
    private static final BigDecimal MAX_VNPAY_VND = new BigDecimal("9999999999");
    private final SubscriptionPropertyRepository properties;

    public PlanBenefits benefits(Subscription plan) {
        if (!Boolean.TRUE.equals(plan.getSaleEnabled())) {
            throw SubscriptionException.unavailable();
        }
        return validatedBenefits(plan);
    }

    public boolean isRestorationPackage(PlanBenefits benefits) {
        return benefits.maxTrees() == 0 && benefits.maxMembers() == 0 && benefits.maxRetroRestorations() > 0;
    }

    public PlanBenefits validatedBenefits(Subscription plan) {
        if (plan.getPrice() == null
                || plan.getPrice().compareTo(BigDecimal.ZERO) <= 0
                || plan.getPrice().compareTo(MAX_VNPAY_VND) > 0
                || plan.getPrice().stripTrailingZeros().scale() > 0
                || !"VND".equals(plan.getCurrency()) || plan.getDurationDays() == null
                || plan.getDurationDays() < 1 || plan.getDurationDays() > 3650) {
            throw SubscriptionException.unavailable();
        }
        Map<String, String> values = new HashMap<>();
        for (SubscriptionProperty property : properties.findBySubscriptionId(plan.getId())) {
            if (!"MAX_TREES".equals(property.getPropertyKey())
                    && !"MAX_MEMBERS".equals(property.getPropertyKey())
                    && !"MAX_RETRO_RESTORATIONS".equals(property.getPropertyKey())) {
                throw SubscriptionException.unavailable();
            }
            if (values.containsKey(property.getPropertyKey())) {
                throw SubscriptionException.unavailable();
            }
            values.put(property.getPropertyKey(), property.getPropertyValue());
        }
        return new PlanBenefits(limit(values.get("MAX_TREES")), limit(values.get("MAX_MEMBERS")),
                limit(values.getOrDefault("MAX_RETRO_RESTORATIONS", "0")));
    }

    private int limit(String raw) {
        if (raw == null || !raw.matches("[0-9]{1,9}")) {
            throw SubscriptionException.unavailable();
        }
        try {
            int value = Integer.parseInt(raw);
            if (value > 1_000_000) {
                throw SubscriptionException.unavailable();
            }
            return value;
        } catch (NumberFormatException ex) {
            throw SubscriptionException.unavailable();
        }
    }
}
