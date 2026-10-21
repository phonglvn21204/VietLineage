package com.company.project.module.subscription;

import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.support.VnpayGateway;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VnpayGatewayTest {
    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    @Test
    void sandboxUrlIsSignedAndAmountUsesVndMinorUnits() {
        var gateway = new VnpayGateway(true, "TESTTMN1", SECRET, "https://example.test/return");
        var order = SubscriptionOrder.builder().orderCode("S123")
                .amount(new BigDecimal("12000.00")).paymentExpiresAt(Instant.parse("2026-11-01T00:15:00Z")).build();
        String url = gateway.paymentUrl(order, "127.0.0.1");
        assertThat(url).startsWith("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?");
        Map<String, String> fields = Arrays.stream(URI.create(url).getRawQuery().split("&"))
                .map(part -> part.split("=", 2))
                .collect(Collectors.toMap(part -> part[0], part -> URLDecoder.decode(part[1], StandardCharsets.UTF_8)));
        assertThat(fields.get("vnp_Amount")).isEqualTo("1200000");
        assertThat(fields.get("vnp_ExpireDate")).isEqualTo("20261101071500");
        assertThat(fields.get("vnp_TxnRef")).isEqualTo("S123");
        Map<String, String> changed = new TreeMap<>(fields);
        changed.put("vnp_Amount", "1200100");
        assertThat(fields.get("vnp_SecureHash")).hasSize(128);
        assertThatThrownBy(() -> gateway.verify(changed)).isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> VnpayGateway.amount(new BigDecimal("1.50")))
                .isInstanceOf(SubscriptionException.class);
    }

    @Test
    void unconfiguredGatewayDoesNotIssueSandboxUrl() {
        var gateway = new VnpayGateway(false, "", "", "");
        assertThatThrownBy(() -> gateway.paymentUrl(SubscriptionOrder.builder().build(), "127.0.0.1"))
                .isInstanceOf(SubscriptionException.class)
                .hasMessage("Subscription payment is unavailable");
    }
}
