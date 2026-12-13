package com.company.project.module.subscription;

import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.support.VnpayGateway;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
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

    @Test
    void configurationChecksEveryRequiredProviderSetting() {
        assertThat(new VnpayGateway(false, "TESTTMN1", SECRET, "https://example.test").available()).isFalse();
        assertThat(new VnpayGateway(true, "short", SECRET, "https://example.test").available()).isFalse();
        assertThat(new VnpayGateway(true, "TESTTMN1", "short", "https://example.test").available()).isFalse();
        assertThat(new VnpayGateway(true, "TESTTMN1", SECRET, "http://example.test").available()).isFalse();
        assertThat(new VnpayGateway(true, "TESTTMN1", SECRET, "https://example.test").available()).isTrue();
        assertThatThrownBy(() -> new VnpayGateway(true, "bad-code", SECRET, "https://example.test").requireAvailable())
                .isInstanceOf(SubscriptionException.class);
    }

    @Test
    void urlUsesExplicitCheckoutDateAndSafeLoopbackWhenClientAddressIsMissingOrInvalid() {
        var gateway = new VnpayGateway(true, "TESTTMN1", SECRET, "https://example.test/return?x=1");
        for (String address : new String[]{null, "x".repeat(46)}) {
            var order = SubscriptionOrder.builder().orderCode("order / 1").amount(new BigDecimal("100"))
                    .checkoutCreatedAt(Instant.parse("2026-11-01T00:00:00Z"))
                    .paymentExpiresAt(Instant.parse("2026-11-01T00:15:00Z")).build();
            String url = gateway.paymentUrl(order, address);
            Map<String, String> fields = decode(url);
            assertThat(fields.get("vnp_IpAddr")).isEqualTo("127.0.0.1");
            assertThat(fields.get("vnp_CreateDate")).isEqualTo("20261101070000");
            assertThat(fields.get("vnp_TxnRef")).isEqualTo("order / 1");
            assertThat(fields.get("vnp_SecureHash")).hasSize(128);
        }
        assertThat(decode(gateway.paymentUrl(SubscriptionOrder.builder().orderCode("S2")
                .amount(BigDecimal.ONE).paymentExpiresAt(Instant.parse("2026-11-01T00:15:00Z")).build(), "::1"))
                .get("vnp_CreateDate")).isEqualTo("20261101070000");
    }

    @Test
    void validCallbackVerifiesCanonicalSignatureAndOptionalFields() throws Exception {
        var gateway = new VnpayGateway(true, "TESTTMN1", SECRET, "https://example.test/return");
        Map<String, String> callback = validCallback();
        callback.put("vnp_SecureHashType", "HmacSHA512");
        callback.put("vnp_EmptyOptional", "");
        callback.put("vnp_SecureHash", signature(callback));

        var verified = gateway.verify(callback);
        assertThat(verified.orderCode()).isEqualTo("S123");
        assertThat(verified.amount()).isEqualByComparingTo("1200000");
        assertThat(verified.successful()).isTrue();
        assertThat(verified.digest()).hasSize(64);
    }

    @Test
    void signedButUnsuccessfulCallbackIsStillVerifiedAsUnsuccessful() throws Exception {
        var gateway = new VnpayGateway(true, "TESTTMN1", SECRET, "https://example.test/return");
        Map<String, String> callback = validCallback();
        callback.put("vnp_ResponseCode", "24");
        callback.put("vnp_PayDate", "bad");
        callback.remove("vnp_PayDate");
        callback.put("vnp_SecureHash", signature(callback));
        assertThat(gateway.verify(callback).successful()).isFalse();
    }

    @Test
    void callbackRejectsMalformedShapeSignatureAndBusinessFields() throws Exception {
        var gateway = new VnpayGateway(true, "TESTTMN1", SECRET, "https://example.test/return");
        assertInvalid(gateway, Map.of());
        Map<String, String> valid = validCallback();
        valid.put("vnp_SecureHash", "0".repeat(128));
        assertInvalid(gateway, valid);

        for (String key : new String[]{"SecureHash", "vnp_bad-claim"}) {
            Map<String, String> malformed = validCallback();
            malformed.put(key, "x");
            malformed.put("vnp_SecureHash", signature(malformed));
            assertInvalid(gateway, malformed);
        }
        Map<String, String> tooMany = validCallback();
        for (int i = 0; i < 34; i++) tooMany.put("vnp_extra" + i, "x");
        tooMany.put("vnp_SecureHash", signature(tooMany));
        assertInvalid(gateway, tooMany);

        for (String key : new String[]{"vnp_TmnCode", "vnp_TxnRef", "vnp_TransactionNo", "vnp_ResponseCode",
                "vnp_TransactionStatus", "vnp_PayDate", "vnp_Amount"}) {
            Map<String, String> bad = validCallback();
            bad.put(key, key.equals("vnp_PayDate") ? "bad" : "invalid value");
            bad.put("vnp_SecureHash", signature(bad));
            assertInvalid(gateway, bad);
        }
        Map<String, String> oversized = validCallback();
        oversized.put("vnp_OrderInfo", "x".repeat(501));
        oversized.put("vnp_SecureHash", signature(oversized));
        assertInvalid(gateway, oversized);
    }

    @Test
    void amountRejectsNullAndFractionalValues() {
        assertThatThrownBy(() -> VnpayGateway.amount(null)).isInstanceOf(SubscriptionException.class);
        assertThatThrownBy(() -> VnpayGateway.amount(new BigDecimal("1.01"))).isInstanceOf(SubscriptionException.class);
        assertThat(VnpayGateway.amount(new BigDecimal("0"))).isEqualTo("0");
    }

    @Test
    void callbackRejectsMissingSignedBusinessFieldsAndNullValues() throws Exception {
        var gateway = new VnpayGateway(true, "TESTTMN1", SECRET, "https://example.test/return");
        Map<String, String> missingHash = validCallback();
        assertInvalid(gateway, missingHash);
        for (String key : new String[]{"vnp_TxnRef", "vnp_TransactionNo", "vnp_ResponseCode",
                "vnp_TransactionStatus", "vnp_Amount"}) {
            Map<String, String> missing = validCallback();
            missing.remove(key);
            missing.put("vnp_SecureHash", signature(missing));
            assertInvalid(gateway, missing);
        }
        Map<String, String> nullValue = validCallback();
        nullValue.put("vnp_OrderInfo", null);
        assertInvalid(gateway, nullValue);
        Map<String, String> secondFailureCode = validCallback();
        secondFailureCode.put("vnp_TransactionStatus", "02");
        secondFailureCode.put("vnp_SecureHash", signature(secondFailureCode));
        assertThat(gateway.verify(secondFailureCode).successful()).isFalse();
    }

    private static Map<String, String> validCallback() {
        return new TreeMap<>(Map.of("vnp_TmnCode", "TESTTMN1", "vnp_TxnRef", "S123", "vnp_TransactionNo", "12345",
                "vnp_ResponseCode", "00", "vnp_TransactionStatus", "00", "vnp_PayDate", "20261101071500",
                "vnp_Amount", "1200000"));
    }

    private static String signature(Map<String, String> values) throws Exception {
        String canonical = values.entrySet().stream()
                .filter(entry -> !entry.getKey().equals("vnp_SecureHash") && !entry.getKey().equals("vnp_SecureHashType"))
                .filter(entry -> !entry.getValue().isEmpty())
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
    }

    private static Map<String, String> decode(String url) {
        return Arrays.stream(URI.create(url).getRawQuery().split("&"))
                .map(part -> part.split("=", 2))
                .collect(Collectors.toMap(part -> part[0], part -> URLDecoder.decode(part[1], StandardCharsets.UTF_8)));
    }

    private static void assertInvalid(VnpayGateway gateway, Map<String, String> input) {
        assertThatThrownBy(() -> gateway.verify(input)).isInstanceOf(SubscriptionException.class);
    }
}
