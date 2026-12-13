package com.company.project.module.donation;

import com.company.project.module.donation.support.SePayBankHubProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SePayBankHubPropertiesDecisionBoundaryTest {
    @Test
    void onlyPinnedBankHubOriginsMapToAnEnvironment() {
        SePayBankHubProperties properties = valid();
        assertThat(properties.getEnvironment()).isEqualTo("SANDBOX");
        properties.validate();

        properties.setBaseUrl("https://bankhub-api.sepay.vn");
        assertThat(properties.getEnvironment()).isEqualTo("LIVE");
        properties.validate();

        properties.setBaseUrl("https://example.test");
        assertThatThrownBy(properties::validatedBaseUri).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(properties::getEnvironment).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void connectAndReadTimeoutsStayInsideTheirIndependentBounds() {
        assertInvalid(p -> p.setConnectTimeout(null));
        assertInvalid(p -> p.setConnectTimeout(Duration.ofMillis(99)));
        assertInvalid(p -> p.setConnectTimeout(Duration.ofSeconds(11)));
        assertInvalid(p -> p.setReadTimeout(null));
        assertInvalid(p -> p.setReadTimeout(Duration.ofMillis(99)));
        assertInvalid(p -> p.setReadTimeout(Duration.ofSeconds(21)));

        SePayBankHubProperties lower = valid();
        lower.setConnectTimeout(Duration.ofMillis(100));
        lower.setReadTimeout(Duration.ofMillis(100));
        lower.validate();

        SePayBankHubProperties upper = valid();
        upper.setConnectTimeout(Duration.ofSeconds(10));
        upper.setReadTimeout(Duration.ofSeconds(20));
        upper.validate();
    }

    @Test
    void paymentExpiryAndCompletionRedirectRejectUnsafeValues() {
        assertInvalid(p -> p.setPaymentExpiryMinutes(4));
        assertInvalid(p -> p.setPaymentExpiryMinutes(1441));
        assertInvalid(p -> p.setCompletionRedirectUri(null));
        assertInvalid(p -> p.setCompletionRedirectUri("%%%"));
        assertInvalid(p -> p.setCompletionRedirectUri("http://example.test/complete"));
        assertInvalid(p -> p.setCompletionRedirectUri("https:/missing-host"));
        assertInvalid(p -> p.setCompletionRedirectUri("https://user@example.test/complete"));
        assertInvalid(p -> p.setCompletionRedirectUri("https://example.test/complete#fragment"));

        SePayBankHubProperties minimum = valid();
        minimum.setPaymentExpiryMinutes(5);
        minimum.setCompletionRedirectUri("https://example.test/complete?flow=donation");
        minimum.validate();

        SePayBankHubProperties maximum = valid();
        maximum.setPaymentExpiryMinutes(1440);
        maximum.validate();
    }

    private void assertInvalid(java.util.function.Consumer<SePayBankHubProperties> mutation) {
        SePayBankHubProperties properties = valid();
        mutation.accept(properties);
        assertThatThrownBy(properties::validate).isInstanceOf(IllegalArgumentException.class);
    }

    private SePayBankHubProperties valid() {
        SePayBankHubProperties properties = new SePayBankHubProperties();
        properties.setCompletionRedirectUri("");
        return properties;
    }
}
