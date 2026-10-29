package com.company.project.module.subscription.support;

import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.exception.SubscriptionException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** VNPAY Pay 2.1.0 sandbox URL and IPN checksum. No external call is made while holding a DB lock. */
@Component
public class VnpayGateway {
    private static final String URL = "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private final boolean enabled;
    private final String tmnCode;
    private final String hashSecret;
    private final String returnUrl;

    public VnpayGateway(@Value("${app.subscription.vnpay.sandbox-enabled:false}") boolean enabled,
                        @Value("${app.subscription.vnpay.tmn-code:}") String tmnCode,
                        @Value("${app.subscription.vnpay.hash-secret:}") String hashSecret,
                        @Value("${app.subscription.vnpay.return-url:}") String returnUrl) {
        this.enabled = enabled;
        this.tmnCode = tmnCode;
        this.hashSecret = hashSecret;
        this.returnUrl = returnUrl;
    }

    public void requireAvailable() {
        if (!available()) {
            throw SubscriptionException.payment();
        }
    }

    public boolean available() {
        return enabled && tmnCode.matches("[A-Za-z0-9]{8}") && hashSecret.length() >= 16
                && returnUrl.startsWith("https://");
    }

    public String paymentUrl(SubscriptionOrder order, String clientIp) {
        requireAvailable();
        Map<String, String> fields = new TreeMap<>();
        fields.put("vnp_Version", "2.1.0");
        fields.put("vnp_Command", "pay");
        fields.put("vnp_TmnCode", tmnCode);
        fields.put("vnp_Amount", amount(order.getAmount()));
        fields.put("vnp_CurrCode", "VND");
        fields.put("vnp_TxnRef", order.getOrderCode());
        fields.put("vnp_OrderInfo", "VietLineage subscription " + order.getOrderCode());
        fields.put("vnp_OrderType", "other");
        fields.put("vnp_Locale", "vn");
        fields.put("vnp_ReturnUrl", returnUrl);
        fields.put("vnp_IpAddr", clientIp == null || clientIp.length() > 45 ? "127.0.0.1" : clientIp);
        fields.put("vnp_CreateDate", DATE.format(order.getCheckoutCreatedAt() != null
                ? order.getCheckoutCreatedAt() : order.getPaymentExpiresAt().minusSeconds(900)));
        fields.put("vnp_ExpireDate", DATE.format(order.getPaymentExpiresAt()));
        String canonical = canonical(fields);
        return URL + "?" + canonical + "&vnp_SecureHash=" + sign(canonical);
    }

    public Notification verify(Map<String, String> input) {
        requireAvailable();
        if (input.size() < 7 || input.size() > 40 || input.entrySet().stream().anyMatch(e ->
                !e.getKey().matches("vnp_[A-Za-z0-9_]{1,64}") || e.getValue() == null
                        || e.getValue().length() > 500)) {
            throw SubscriptionException.invalid();
        }
        String supplied = input.get("vnp_SecureHash");
        if (supplied == null || !supplied.matches("[0-9a-fA-F]{128}")) {
            throw SubscriptionException.invalid();
        }
        Map<String, String> signed = new TreeMap<>(input);
        signed.remove("vnp_SecureHash");
        signed.remove("vnp_SecureHashType");
        byte[] actual = HexFormat.of().parseHex(supplied.toLowerCase());
        byte[] expected = HexFormat.of().parseHex(sign(canonical(signed)));
        if (!MessageDigest.isEqual(actual, expected)) {
            throw SubscriptionException.invalid();
        }
        String code = input.get("vnp_TxnRef");
        String transaction = input.get("vnp_TransactionNo");
        String response = input.get("vnp_ResponseCode");
        String status = input.get("vnp_TransactionStatus");
        String payDate = input.get("vnp_PayDate");
        String amount = input.get("vnp_Amount");
        if (!tmnCode.equals(input.get("vnp_TmnCode")) || code == null || !code.matches("[A-Za-z0-9]{1,100}")
                || transaction == null || !transaction.matches("[0-9]{1,15}")
                || response == null || !response.matches("[0-9]{2}")
                || status == null || !status.matches("[0-9]{2}")
                || (payDate != null && !payDate.matches("[0-9]{14}"))
                || amount == null || !amount.matches("[0-9]{1,12}")) {
            throw SubscriptionException.invalid();
        }
        String digest = sha256(canonical(signed));
        return new Notification(code, transaction, new BigDecimal(amount), response, status, payDate, digest);
    }

    public static String amount(BigDecimal value) {
        try {
            return value.toBigIntegerExact().multiply(BigInteger.valueOf(100)).toString();
        } catch (ArithmeticException | NullPointerException ex) {
            throw SubscriptionException.invalid();
        }
    }

    private String canonical(Map<String, String> fields) {
        return new TreeMap<>(fields).entrySet().stream()
                .filter(e -> !e.getValue().isEmpty())
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private String sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(hashSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw SubscriptionException.payment();
        }
    }

    private String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }

    public record Notification(String orderCode, String transactionNo, BigDecimal amount,
                               String responseCode, String transactionStatus, String payDate, String digest) {
        public boolean successful() {
            return "00".equals(responseCode) && "00".equals(transactionStatus);
        }
    }
}
