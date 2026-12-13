package com.company.project.module.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.support.VnpayGateway;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class VnpayGatewayDecisionBoundaryTest {
    private static final String SECRET = "0123456789abcdef";

    @Test
    void availabilityRequiresEveryConfigurationComponent() {
        assertThat(new VnpayGateway(false, "TESTTMN1", SECRET, "https://example.test/return").available()).isFalse();
        assertThat(new VnpayGateway(true, "SHORT", SECRET, "https://example.test/return").available()).isFalse();
        assertThat(new VnpayGateway(true, "TEST-TM1", SECRET, "https://example.test/return").available()).isFalse();
        assertThat(new VnpayGateway(true, "TESTTMN1", "short", "https://example.test/return").available()).isFalse();
        assertThat(new VnpayGateway(true, "TESTTMN1", SECRET, "http://example.test/return").available()).isFalse();
        assertThat(new VnpayGateway(true, "TESTTMN1", SECRET, "https://example.test/return").available()).isTrue();
    }

    @Test
    void amountAcceptsWholeValuesAndRejectsNullOrFractionalValues() {
        assertThat(VnpayGateway.amount(BigDecimal.ZERO)).isEqualTo("0");
        assertThat(VnpayGateway.amount(new BigDecimal("12000.00"))).isEqualTo("1200000");
        assertThatThrownBy(() -> VnpayGateway.amount(null)).isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> VnpayGateway.amount(new BigDecimal("0.01"))).isInstanceOf(SubscriptionException.class);
    }

    @Test
    void paymentUrlFallsBackToLoopbackForMissingOrOversizedClientIpAndFallbackCreateTime() {
        VnpayGateway gateway = gateway();
        SubscriptionOrder order = SubscriptionOrder.builder()
                .orderCode("ORDER123")
                .amount(new BigDecimal("1000"))
                .paymentExpiresAt(Instant.parse("2026-12-14T01:15:00Z"))
                .build();

        String missing = gateway.paymentUrl(order, null);
        String oversized = gateway.paymentUrl(order, "x".repeat(46));

        assertThat(missing).contains("vnp_IpAddr=127.0.0.1", "vnp_CreateDate=20261214080000");
        assertThat(oversized).contains("vnp_IpAddr=127.0.0.1");
    }

    @Test
    void paymentUrlUsesExplicitCheckoutTimeAndKeepsValidClientIp() {
        VnpayGateway gateway = gateway();
        SubscriptionOrder order = SubscriptionOrder.builder()
                .orderCode("ORDER123")
                .amount(new BigDecimal("1000"))
                .checkoutCreatedAt(Instant.parse("2026-12-14T01:01:02Z"))
                .paymentExpiresAt(Instant.parse("2026-12-14T01:15:00Z"))
                .build();

        String url = gateway.paymentUrl(order, "203.0.113.1");

        assertThat(url).contains("vnp_IpAddr=203.0.113.1", "vnp_CreateDate=20261214080102");
    }

    @Test
    void verifyRejectsEnvelopeSizeInvalidKeysNullLongValuesAndMalformedHashBeforeSignatureCheck() {
        assertInvalid(Map.of());

        Map<String, String> badKey = seven();
        badKey.put("bad", "x");
        assertInvalid(badKey);

        Map<String, String> nullValue = seven();
        nullValue.put("vnp_One", null);
        assertInvalid(nullValue);

        Map<String, String> tooLong = seven();
        tooLong.put("vnp_One", "x".repeat(501));
        assertInvalid(tooLong);

        Map<String, String> hashMissing = seven();
        hashMissing.remove("vnp_SecureHash");
        assertInvalid(hashMissing);

        Map<String, String> hashBad = seven();
        hashBad.put("vnp_SecureHash", "z".repeat(128));
        assertInvalid(hashBad);
    }

    @Test
    void notificationSuccessRequiresBothResponseAndTransactionStatus() {
        assertThat(new VnpayGateway.Notification("O", "1", BigDecimal.ONE, "00", "00", null, "d").successful())
                .isTrue();
        assertThat(new VnpayGateway.Notification("O", "1", BigDecimal.ONE, "01", "00", null, "d").successful())
                .isFalse();
        assertThat(new VnpayGateway.Notification("O", "1", BigDecimal.ONE, "00", "01", null, "d").successful())
                .isFalse();
    }

    private Map<String, String> seven() {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("vnp_One", "1");
        values.put("vnp_Two", "2");
        values.put("vnp_Three", "3");
        values.put("vnp_Four", "4");
        values.put("vnp_Five", "5");
        values.put("vnp_Six", "6");
        values.put("vnp_SecureHash", "0".repeat(128));
        return values;
    }

    private VnpayGateway gateway() {
        return new VnpayGateway(true, "TESTTMN1", SECRET, "https://example.test/return");
    }

    private void assertInvalid(Map<String, String> input) {
        assertThatThrownBy(() -> gateway().verify(input)).isInstanceOf(SubscriptionException.class);
    }
}
