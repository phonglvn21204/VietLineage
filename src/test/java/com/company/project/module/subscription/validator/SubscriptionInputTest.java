package com.company.project.module.subscription.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.subscription.exception.SubscriptionException;
import org.junit.jupiter.api.Test;

class SubscriptionInputTest {
    @Test
    void parsesOrdersAndValidatesContentType() {
        var order = SubscriptionInput.order("{\"planCode\":\"PRO\",\"planVersion\":2}");
        assertThat(order.planCode()).isEqualTo("PRO");
        assertThat(order.planVersion()).isEqualTo(2);
        assertThat(SubscriptionInput.cancel("{\"version\":3}").version()).isEqualTo(3);
        assertThat(SubscriptionInput.cancelSubscription("{\"periodId\":9}")).isEqualTo(9);
        SubscriptionInput.contentType("application/json; charset=utf-8");
    }

    @Test
    void rejectsMalformedOrdersVersionsAndContentTypes() {
        assertThatThrownBy(() -> SubscriptionInput.order("{\"planCode\":\"PRO\",\"planVersion\":-1}"))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> SubscriptionInput.order("{\"planCode\":\"PRO\"}"))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> SubscriptionInput.cancel("{\"version\":1,\"extra\":2}"))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> SubscriptionInput.cancelSubscription("{\"periodId\":0}"))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> SubscriptionInput.order("{\"planCode\":\"PRO\"} trailing"))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> SubscriptionInput.contentType("text/plain"))
                .isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> SubscriptionInput.contentType("not a media type"))
                .isInstanceOf(SubscriptionException.class);
    }
}
