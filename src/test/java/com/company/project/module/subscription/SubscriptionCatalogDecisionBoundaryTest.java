package com.company.project.module.subscription;

import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionProperty;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.model.PlanBenefits;
import com.company.project.module.subscription.repository.SubscriptionPropertyRepository;
import com.company.project.module.subscription.support.SubscriptionCatalog;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SubscriptionCatalogDecisionBoundaryTest {
    private final SubscriptionPropertyRepository properties = mock(SubscriptionPropertyRepository.class);
    private final SubscriptionCatalog catalog = new SubscriptionCatalog(properties);

    @Test
    void validCatalogLoadsLimitsAndDistinguishesRestorationOnlyPackages() {
        Subscription plan = validPlan();
        when(properties.findBySubscriptionId(7L)).thenReturn(List.of(
                property("MAX_TREES", "2"),
                property("MAX_MEMBERS", "500"),
                property("MAX_RETRO_RESTORATIONS", "3")));

        PlanBenefits benefits = catalog.benefits(plan);
        assertThat(benefits.maxTrees()).isEqualTo(2);
        assertThat(benefits.maxMembers()).isEqualTo(500);
        assertThat(benefits.maxRetroRestorations()).isEqualTo(3);
        assertThat(catalog.isRestorationPackage(benefits)).isFalse();

        assertThat(catalog.isRestorationPackage(new PlanBenefits(0, 0, 1))).isTrue();
        assertThat(catalog.isRestorationPackage(new PlanBenefits(1, 0, 1))).isFalse();
        assertThat(catalog.isRestorationPackage(new PlanBenefits(0, 1, 1))).isFalse();
        assertThat(catalog.isRestorationPackage(new PlanBenefits(0, 0, 0))).isFalse();

        when(properties.findBySubscriptionId(7L)).thenReturn(List.of(
                property("MAX_TREES", "1"),
                property("MAX_MEMBERS", "2")));
        assertThat(catalog.validatedBenefits(plan).maxRetroRestorations()).isZero();
    }

    @Test
    void saleFlagAndEveryIndependentPlanConstraintAreEnforced() {
        Subscription disabled = validPlan();
        disabled.setSaleEnabled(false);
        assertUnavailable(() -> catalog.benefits(disabled));
        Subscription unspecified = validPlan();
        unspecified.setSaleEnabled(null);
        assertUnavailable(() -> catalog.benefits(unspecified));

        assertPlanInvalid(p -> p.setPrice(null));
        assertPlanInvalid(p -> p.setPrice(BigDecimal.ZERO));
        assertPlanInvalid(p -> p.setPrice(new BigDecimal("10000000000")));
        assertPlanInvalid(p -> p.setPrice(new BigDecimal("10.5")));
        assertPlanInvalid(p -> p.setCurrency("USD"));
        assertPlanInvalid(p -> p.setDurationDays(null));
        assertPlanInvalid(p -> p.setDurationDays(0));
        assertPlanInvalid(p -> p.setDurationDays(3651));
    }

    @Test
    void propertyRowsRejectUnknownDuplicateMissingOrOutOfRangeLimits() {
        Subscription plan = validPlan();

        when(properties.findBySubscriptionId(7L)).thenReturn(List.of(
                property("UNKNOWN", "1"), property("MAX_TREES", "1"), property("MAX_MEMBERS", "1")));
        assertUnavailable(() -> catalog.validatedBenefits(plan));

        when(properties.findBySubscriptionId(7L)).thenReturn(List.of(
                property("MAX_TREES", "1"), property("MAX_TREES", "2"), property("MAX_MEMBERS", "1")));
        assertUnavailable(() -> catalog.validatedBenefits(plan));

        when(properties.findBySubscriptionId(7L)).thenReturn(List.of(property("MAX_MEMBERS", "1")));
        assertUnavailable(() -> catalog.validatedBenefits(plan));

        when(properties.findBySubscriptionId(7L)).thenReturn(List.of(property("MAX_TREES", "1")));
        assertUnavailable(() -> catalog.validatedBenefits(plan));

        when(properties.findBySubscriptionId(7L)).thenReturn(List.of(
                property("MAX_TREES", "1.5"), property("MAX_MEMBERS", "1")));
        assertUnavailable(() -> catalog.validatedBenefits(plan));

        when(properties.findBySubscriptionId(7L)).thenReturn(List.of(
                property("MAX_TREES", "1000001"), property("MAX_MEMBERS", "1")));
        assertUnavailable(() -> catalog.validatedBenefits(plan));

        when(properties.findBySubscriptionId(7L)).thenReturn(List.of(
                property("MAX_TREES", "1234567890"), property("MAX_MEMBERS", "1")));
        assertUnavailable(() -> catalog.validatedBenefits(plan));
    }

    private void assertPlanInvalid(java.util.function.Consumer<Subscription> mutation) {
        Subscription plan = validPlan();
        mutation.accept(plan);
        assertUnavailable(() -> catalog.validatedBenefits(plan));
    }

    private void assertUnavailable(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(SubscriptionException.class)
                .extracting("errorCode").isEqualTo("SUBSCRIPTION_PLAN_UNAVAILABLE");
    }

    private Subscription validPlan() {
        return Subscription.builder()
                .id(7L)
                .name("Synthetic")
                .code("SYNTHETIC")
                .price(new BigDecimal("1000"))
                .currency("VND")
                .durationDays(30)
                .saleEnabled(true)
                .build();
    }

    private SubscriptionProperty property(String key, String value) {
        return SubscriptionProperty.builder().propertyKey(key).propertyValue(value).build();
    }
}
