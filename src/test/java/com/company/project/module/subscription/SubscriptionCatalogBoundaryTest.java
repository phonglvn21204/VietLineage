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

class SubscriptionCatalogBoundaryTest {
    private final SubscriptionPropertyRepository properties = mock(SubscriptionPropertyRepository.class);
    private final SubscriptionCatalog catalog = new SubscriptionCatalog(properties);

    @Test
    void validatesVndPlanAndUsesDefaultsForOptionalRestorationLimit() {
        Subscription plan = plan("100", "VND", 3650);
        when(properties.findBySubscriptionId(1L)).thenReturn(List.of(
                property("MAX_TREES", "3"), property("MAX_MEMBERS", "500")));
        var benefits = catalog.benefits(plan);
        assertThat(benefits.maxTrees()).isEqualTo(3);
        assertThat(benefits.maxMembers()).isEqualTo(500);
        assertThat(benefits.maxRetroRestorations()).isZero();
        assertThat(catalog.isRestorationPackage(benefits)).isFalse();

        when(properties.findBySubscriptionId(2L)).thenReturn(List.of(
                property("MAX_TREES", "0"), property("MAX_MEMBERS", "0"), property("MAX_RETRO_RESTORATIONS", "2")));
        assertThat(catalog.isRestorationPackage(catalog.validatedBenefits(planWithId(2L)))).isTrue();
    }

    @Test
    void rejectsUnavailableOrMalformedPlanProperties() {
        assertUnavailable(() -> catalog.benefits(planWithSale(false)));
        for (Subscription malformed : List.of(
                plan(null, "VND", 30), plan("0", "VND", 30), plan("10000000000", "VND", 30),
                plan("1.5", "VND", 30), plan("1", "USD", 30), plan("1", "VND", null),
                plan("1", "VND", 0), plan("1", "VND", 3651))) {
            when(properties.findBySubscriptionId(1L)).thenReturn(List.of());
            assertUnavailable(() -> catalog.validatedBenefits(malformed));
        }
        when(properties.findBySubscriptionId(1L)).thenReturn(List.of(property("UNSUPPORTED", "1")));
        assertUnavailable(() -> catalog.validatedBenefits(plan("1", "VND", 30)));
        when(properties.findBySubscriptionId(1L)).thenReturn(List.of(property("MAX_TREES", "1"), property("MAX_TREES", "2")));
        assertUnavailable(() -> catalog.validatedBenefits(plan("1", "VND", 30)));
    }

    @Test
    void eachLimitMustBeAnUnsignedBoundedInteger() {
        for (String raw : new String[]{null, "", "-1", "1.0", "1000000000", "1000001", " 1"}) {
            when(properties.findBySubscriptionId(1L)).thenReturn(List.of(property("MAX_TREES", raw)));
            assertUnavailable(() -> catalog.validatedBenefits(plan("1", "VND", 1)));
        }
    }

    @Test
    void restorationPackageNeedsBothZeroTreeAndMemberCapacityAndPositiveQuota() {
        assertThat(catalog.isRestorationPackage(new PlanBenefits(0, 1, 2))).isFalse();
        assertThat(catalog.isRestorationPackage(new PlanBenefits(0, 0, 0))).isFalse();
        assertThat(catalog.isRestorationPackage(new PlanBenefits(0, 0, 2))).isTrue();
    }

    private static Subscription plan(String price, String currency, Integer days) {
        return Subscription.builder().id(1L).price(price == null ? null : new BigDecimal(price)).currency(currency)
                .durationDays(days).saleEnabled(true).build();
    }

    private static Subscription planWithId(long id) {
        return Subscription.builder().id(id).price(BigDecimal.ONE).currency("VND").durationDays(30).saleEnabled(true).build();
    }

    private static Subscription planWithSale(boolean enabled) {
        var plan = plan("1", "VND", 30);
        plan.setSaleEnabled(enabled);
        return plan;
    }

    private static SubscriptionProperty property(String key, String value) {
        return SubscriptionProperty.builder().propertyKey(key).propertyValue(value).build();
    }

    private static void assertUnavailable(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(SubscriptionException.class);
    }
}
