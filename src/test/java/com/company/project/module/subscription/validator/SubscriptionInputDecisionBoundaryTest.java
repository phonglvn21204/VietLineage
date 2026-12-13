package com.company.project.module.subscription.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.subscription.exception.SubscriptionException;
import org.junit.jupiter.api.Test;

class SubscriptionInputDecisionBoundaryTest {
    @Test
    void orderRequiresExactlyPlanCodeAndNonnegativeIntegralVersion() {
        var request = SubscriptionInput.order("{\"planCode\":\"PRO\",\"planVersion\":0}");
        assertThat(request.planCode()).isEqualTo("PRO");
        assertThat(request.planVersion()).isZero();

        for (String raw : new String[]{
                "{}",
                "{\"planCode\":\"PRO\"}",
                "{\"planCode\":1,\"planVersion\":0}",
                "{\"planCode\":\"PRO\",\"planVersion\":-1}",
                "{\"planCode\":\"PRO\",\"planVersion\":1.5}",
                "{\"planCode\":\"PRO\",\"planVersion\":9223372036854775808}",
                "{\"planCode\":\"PRO\",\"planVersion\":0,\"extra\":1}"}) {
            assertInvalid(() -> SubscriptionInput.order(raw));
        }
    }

    @Test
    void cancelRequiresExactlyOneNonnegativeVersion() {
        assertThat(SubscriptionInput.cancel("{\"version\":0}").version()).isZero();
        assertInvalid(() -> SubscriptionInput.cancel("{}"));
        assertInvalid(() -> SubscriptionInput.cancel("{\"version\":-1}"));
        assertInvalid(() -> SubscriptionInput.cancel("{\"version\":\"0\"}"));
        assertInvalid(() -> SubscriptionInput.cancel("{\"version\":0,\"extra\":1}"));
    }

    @Test
    void cancelSubscriptionRequiresPositiveLongPeriodId() {
        assertThat(SubscriptionInput.cancelSubscription("{\"periodId\":1}")).isEqualTo(1L);
        for (String raw : new String[]{
                "{}","{\"periodId\":0}","{\"periodId\":-1}","{\"periodId\":1.5}",
                "{\"periodId\":9223372036854775808}"}) {
            assertInvalid(() -> SubscriptionInput.cancelSubscription(raw));
        }
    }

    @Test
    void contentTypeRequiresApplicationJsonCompatibleMediaType() {
        SubscriptionInput.contentType("application/json");
        SubscriptionInput.contentType("application/json; charset=UTF-8");
        assertInvalid(() -> SubscriptionInput.contentType(null));
        assertInvalid(() -> SubscriptionInput.contentType("text/plain"));
        assertInvalid(() -> SubscriptionInput.contentType("not a type"));
    }

    @Test
    void parserRejectsNullOversizeNonObjectEmptyUnknownDuplicateAndTrailingInput() {
        assertInvalid(() -> SubscriptionInput.cancel(null));
        assertInvalid(() -> SubscriptionInput.cancel("x".repeat(2049)));
        assertInvalid(() -> SubscriptionInput.cancel("[]"));
        assertInvalid(() -> SubscriptionInput.cancel("{}"));
        assertInvalid(() -> SubscriptionInput.cancel("{\"unknown\":1}"));
        assertInvalid(() -> SubscriptionInput.cancel("{\"version\":1,\"version\":2}"));
        assertInvalid(() -> SubscriptionInput.cancel("{\"version\":1}{}"));
    }

    private void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(SubscriptionException.class);
    }
}
