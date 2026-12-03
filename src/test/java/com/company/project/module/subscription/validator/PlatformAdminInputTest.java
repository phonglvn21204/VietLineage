package com.company.project.module.subscription.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.subscription.exception.SubscriptionException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class PlatformAdminInputTest {
    @Test
    void parsesCreateUpdateSettingsAndTimeInputs() {
        var created = PlatformAdminInput.plan(
                "{\"code\":\"PRO_1\",\"name\":\"Pro\",\"description\":\"Plan\",\"price\":10000,"
                        + "\"currency\":\"VND\",\"durationDays\":30,\"maxTrees\":5,\"maxMembers\":100,"
                        + "\"maxRetroRestorations\":2,\"saleEnabled\":true,\"reasonCode\":\"CREATE_PLAN\"}", true);
        assertThat(created.code()).isEqualTo("PRO_1");
        assertThat(created.version()).isNull();
        assertThat(created.terms().price()).isEqualByComparingTo("10000");

        var updated = PlatformAdminInput.plan(
                "{\"version\":2,\"name\":\"Pro\",\"description\":null,\"price\":10000,"
                        + "\"currency\":\"VND\",\"durationDays\":30,\"maxTrees\":5,\"maxMembers\":100,"
                        + "\"maxRetroRestorations\":2,\"saleEnabled\":false,\"reasonCode\":\"UPDATE_PLAN\","
                        + "\"sourceRevisionId\":7}", false);
        assertThat(updated.version()).isEqualTo(2);
        assertThat(updated.sourceRevisionId()).isEqualTo(7);

        var settings = PlatformAdminInput.settings(
                "{\"version\":3,\"freeMaxTrees\":1,\"freeMaxMembers\":10,\"newOrdersEnabled\":true,"
                        + "\"renewalsEnabled\":false,\"checkoutTtlMinutes\":10,\"retroRequestsEnabled\":true,"
                        + "\"acknowledgeReduction\":true,\"reasonCode\":\"CHANGE_SETTINGS\"}");
        assertThat(settings.terms().checkoutTtlMinutes()).isEqualTo(10);
        assertThat(settings.acknowledgeReduction()).isTrue();
        assertThat(PlatformAdminInput.time(null)).isNull();
        assertThat(PlatformAdminInput.time(" ")).isNull();
        assertThat(PlatformAdminInput.time("2026-01-02T03:04:05")).isEqualTo(LocalDateTime.of(2026, 1, 2, 3, 4, 5));
        PlatformAdminInput.page(10, 10);
    }

    @Test
    void rejectsInvalidPlansSettingsPagingAndTimes() {
        String base = "\"name\":\"Pro\",\"description\":\"Plan\",\"price\":10000,"
                + "\"currency\":\"VND\",\"durationDays\":30,\"maxTrees\":5,\"maxMembers\":100,"
                + "\"maxRetroRestorations\":2,\"saleEnabled\":true,\"reasonCode\":\"CREATE_PLAN\"";
        assertThatThrownBy(() -> PlatformAdminInput.plan("{\"code\":\"FREE\"," + base + "}", true))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> PlatformAdminInput.plan("{\"version\":1,\"code\":\"PRO_1\"," + base + "}", false))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> PlatformAdminInput.plan("{\"code\":\"pro\"," + base + "}", true))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> PlatformAdminInput.plan(
                "{\"code\":\"PRO_1\",\"name\":\"Pro\",\"description\":\"Plan\",\"price\":1000,"
                        + "\"currency\":\"VND\",\"durationDays\":30,\"maxTrees\":5,\"maxMembers\":100,"
                        + "\"maxRetroRestorations\":2,\"saleEnabled\":true,\"reasonCode\":\"CREATE_PLAN\"}", true))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> PlatformAdminInput.settings("{\"version\":1}"))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> PlatformAdminInput.page(-1, 10)).isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> PlatformAdminInput.page(0, 101)).isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> PlatformAdminInput.time("1999-01-01T00:00:00"))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> PlatformAdminInput.time("bad"))
                .isInstanceOf(SubscriptionException.class);
    }
}
