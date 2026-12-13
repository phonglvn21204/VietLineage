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

    @Test
    void rejectsAmbiguousPayloadShapeAndNonIntegralIdentifiers() {
        for (String raw : new String[]{null, "", "[]", "null", "{}", "{\"planCode\":\"PRO\",\"planCode\":\"FREE\",\"planVersion\":1}",
                "{\"planCode\":\"PRO\",\"planVersion\":1,\"unexpected\":true}",
                "{\"planCode\":5,\"planVersion\":1}",
                "{\"planCode\":\"PRO\",\"planVersion\":1.5}",
                "{\"planCode\":\"PRO\",\"planVersion\":9223372036854775808}",
                " ".repeat(2049)}) {
            assertThatThrownBy(() -> SubscriptionInput.order(raw)).isInstanceOf(SubscriptionException.class);
        }
        for (String raw : new String[]{"{}", "{\"version\":null}", "{\"version\":\"1\"}",
                "{\"version\":9223372036854775808}", "{\"version\":-1}"}) {
            assertThatThrownBy(() -> SubscriptionInput.cancel(raw)).isInstanceOf(SubscriptionException.class);
        }
        for (String raw : new String[]{"{}", "{\"periodId\":null}", "{\"periodId\":1.5}",
                "{\"periodId\":9223372036854775808}", "{\"periodId\":\"1\"}"}) {
            assertThatThrownBy(() -> SubscriptionInput.cancelSubscription(raw)).isInstanceOf(SubscriptionException.class);
        }
        assertThatThrownBy(() -> SubscriptionInput.contentType(null)).isInstanceOf(SubscriptionException.class);
    }
}
