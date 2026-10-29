package com.company.project.module.subscription;

import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionProperty;
import com.company.project.module.subscription.enums.PaymentEventResult;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import com.company.project.module.subscription.repository.SubscriptionPaymentEventRepository;
import com.company.project.module.subscription.repository.SubscriptionPropertyRepository;
import com.company.project.module.subscription.repository.SubscriptionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.TreeMap;
import java.util.UUID;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

@TestPropertySource(properties = {
        "app.subscription.vnpay.sandbox-enabled=true",
        "app.subscription.vnpay.tmn-code=TESTTMN1",
        "app.subscription.vnpay.hash-secret=0123456789abcdef0123456789abcdef",
        "app.subscription.vnpay.return-url=https://example.test/return",
        "app.subscription.initialize-settings=true"})
class SubscriptionIntegrationTest extends EventIntegrationFixture {
    private static final String SECRET = "0123456789abcdef0123456789abcdef";
    @Autowired private SubscriptionRepository plans;
    @Autowired private SubscriptionPropertyRepository properties;
    @Autowired private SubscriptionOrderRepository subscriptionOrders;
    @Autowired private SubscriptionPaymentEventRepository paymentEvents;
    @Autowired private ClanSubscriptionPeriodRepository periods;
    @SpyBean private AuditLogRepository audits;
    private Subscription plan;
    private long orderBaseline;
    private long eventBaseline;
    private long periodBaseline;

    @BeforeEach
    void subscriptionFixture() {
        plan = plans.saveAndFlush(Subscription.builder().code("TEST_" + UUID.randomUUID())
                .name("Sandbox plan").price(new BigDecimal("12000.00"))
                .currency("VND").durationDays(30).saleEnabled(true).build());
        properties.saveAndFlush(SubscriptionProperty.builder().subscription(plan)
                .propertyKey("MAX_TREES").propertyValue("1").build());
        properties.saveAndFlush(SubscriptionProperty.builder().subscription(plan)
                .propertyKey("MAX_MEMBERS").propertyValue("1").build());
        orderBaseline = subscriptionOrders.count();
        eventBaseline = paymentEvents.count();
        periodBaseline = periods.count();
    }

    @Test
    void paidIpnGrantsExactlyOnePeriodAndEnforcesTreeAndMemberQuota() throws Exception {
        JsonNode created = create("same-key-123456", 201);
        assertThat(created.path("paymentUrl").asText()).contains("sandbox.vnpayment.vn");
        assertThat(create("same-key-123456", 201).path("id").asLong()).isEqualTo(created.path("id").asLong());
        assertThat(send(owner, "GET", "/api/v1/clans/" + clan.getId() + "/subscription", null, 200)
                .at("/data/planCode").asText()).isEqualTo("FREE");

        String ipn = notification(created.path("orderCode").asText(), "123456789", "1200000", "00", "00");
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/v1/subscriptions/payments/ipn?" + ipn))
                .andReturn().getResponse().getContentAsString()).contains("\"RspCode\":\"00\"");
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/v1/subscriptions/payments/ipn?" + ipn))
                .andReturn().getResponse().getContentAsString()).contains("\"RspCode\":\"02\"");
        assertThat(periods.count()).isEqualTo(periodBaseline + 1);
        assertThat(paymentEvents.count()).isEqualTo(eventBaseline + 1);
        assertThat(subscriptionOrders.findById(created.path("id").asLong()).orElseThrow().getOrderState().name())
                .isEqualTo("PAID");
        AuditLog applied = audits.findAll().stream()
                .filter(a -> "SUBSCRIPTION_PAYMENT_APPLIED".equals(a.getAction())
                        && a.getEntityId().equals(created.path("id").asLong())).findFirst().orElseThrow();
        assertThat(json.readTree(applied.getDetails()).path("version").asLong())
                .isEqualTo(subscriptionOrders.findById(created.path("id").asLong()).orElseThrow().getVersion());
        assertThat(send(reader, "GET", "/api/v1/clans/" + clan.getId() + "/subscription", null, 200)
                .at("/data/planCode").asText()).isEqualTo(plan.getCode());
        assertThat(send(owner, "POST", "/api/v1/family-trees",
                Map.of("clanId", clan.getId(), "name", "Second tree"), 409)
                .path("errorCode").asText()).isEqualTo("SUBSCRIPTION_QUOTA_EXCEEDED");
        assertThat(send(owner, "POST", "/api/v1/family-members",
                Map.of("familyTreeId", tree.getId(), "fullName", "Second member"), 409)
                .path("errorCode").asText()).isEqualTo("SUBSCRIPTION_QUOTA_EXCEEDED");
    }

    @Test
    void invalidSignatureAndCancelledLatePaymentNeverGrantEntitlement() throws Exception {
        JsonNode created = create("cancel-key-12345", 201);
        String ipn = notification(created.path("orderCode").asText(), "987654321", "1200000", "00", "00");
        String tampered = ipn.replace("vnp_Amount=1200000", "vnp_Amount=1200100");
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/v1/subscriptions/payments/ipn?" + tampered))
                .andReturn().getResponse().getContentAsString()).contains("\"RspCode\":\"97\"");
        assertThat(paymentEvents.count()).isEqualTo(eventBaseline);
        JsonNode cancelled = send(owner, "POST", "/api/v1/me/subscription-orders/"
                + created.path("id").asLong() + "/cancel", Map.of("version", created.path("version").asLong()), 200);
        assertThat(cancelled.at("/data/state").asText()).isEqualTo("CANCELLED");
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/v1/subscriptions/payments/ipn?" + ipn))
                .andReturn().getResponse().getContentAsString()).contains("\"RspCode\":\"00\"");
        assertThat(periods.count()).isEqualTo(periodBaseline);
        assertThat(paymentEvents.findAll().stream()
                .filter(event -> event.getOrder().getId().equals(created.path("id").asLong()))
                .findFirst().orElseThrow().getResult()).isEqualTo(PaymentEventResult.REVIEW);
    }

    @Test
    void signedAmountMismatchIsRecordedForReviewWithoutGrantingAccess() throws Exception {
        JsonNode created = create("amount-key-12345", 201);
        String ipn = notification(created.path("orderCode").asText(), "111222333", "1200100", "00", "00");
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/v1/subscriptions/payments/ipn?" + ipn))
                .andReturn().getResponse().getContentAsString()).contains("\"RspCode\":\"00\"");
        assertThat(periods.count()).isEqualTo(periodBaseline);
        assertThat(paymentEvents.count()).isEqualTo(eventBaseline + 1);
        assertThat(subscriptionOrders.findById(created.path("id").asLong()).orElseThrow().getOrderState().name())
                .isEqualTo("PAYMENT_REVIEW");
    }

    @Test
    void optionalPayDateCanBeAbsentOnSignedFailureAndPromptSuccess() throws Exception {
        JsonNode created = create("optional-date-key", 201);
        String failed = notification(created.path("orderCode").asText(), "444555666", "1200000", "24", "02", false);
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/v1/subscriptions/payments/ipn?" + failed))
                .andReturn().getResponse().getContentAsString()).contains("\"RspCode\":\"00\"");
        assertThat(periods.count()).isEqualTo(periodBaseline);
        String paid = notification(created.path("orderCode").asText(), "555666777", "1200000", "00", "00", false);
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/v1/subscriptions/payments/ipn?" + paid))
                .andReturn().getResponse().getContentAsString()).contains("\"RspCode\":\"00\"");
        assertThat(periods.count()).isEqualTo(periodBaseline + 1);
        assertThat(paymentEvents.count()).isEqualTo(eventBaseline + 2);
    }

    @Test
    void paidRenewalStartsAfterExistingPeriod() throws Exception {
        JsonNode first = create("renew-key-first", 201);
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/v1/subscriptions/payments/ipn?" + notification(
                first.path("orderCode").asText(), "222333444", "1200000", "00", "00")))
                .andReturn().getResponse().getContentAsString()).contains("\"RspCode\":\"00\"");
        JsonNode second = create("renew-key-second", 201);
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/v1/subscriptions/payments/ipn?" + notification(
                second.path("orderCode").asText(), "333444555", "1200000", "00", "00")))
                .andReturn().getResponse().getContentAsString()).contains("\"RspCode\":\"00\"");
        var ownPeriods = periods.findAll().stream().filter(period -> period.getClan().getId().equals(clan.getId()))
                .sorted(Comparator.comparing(period -> period.getStartsAt())).toList();
        assertThat(ownPeriods).hasSize(2);
        assertThat(ownPeriods.get(1).getStartsAt()).isEqualTo(ownPeriods.get(0).getEndsAt());
        assertThat(ownPeriods.get(1).getEndsAt()).isAfter(ownPeriods.get(1).getStartsAt());
    }

    @Test
    void onlyOwnerCanBuyAndClientCannotSetPriceOrReadOtherBuyerOrder() throws Exception {
        MockHttpServletRequestBuilder outsider = request(HttpMethod.POST,
                "/api/v1/clans/" + clan.getId() + "/subscription-orders")
                .header("Authorization", bearer(reader)).header("Idempotency-Key", "outsider-key-123")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("planCode", plan.getCode(), "planVersion", plan.getVersion())));
        assertThat(mvc.perform(outsider).andReturn().getResponse().getStatus()).isEqualTo(403);
        assertThat(subscriptionOrders.count()).isEqualTo(orderBaseline);
        JsonNode created = create("valid-key-12345", 201);
        assertThat(send(reader, "GET", "/api/v1/me/subscription-orders/" + created.path("id").asLong(), null, 404)
                .path("errorCode").asText()).isEqualTo("SUBSCRIPTION_ORDER_NOT_FOUND");
        MockHttpServletRequestBuilder forged = request(HttpMethod.POST,
                "/api/v1/clans/" + clan.getId() + "/subscription-orders")
                .header("Authorization", bearer(owner)).header("Idempotency-Key", "forged-key-12345")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("planCode", plan.getCode(),
                        "planVersion", plan.getVersion(), "amount", 1)));
        assertThat(mvc.perform(forged).andReturn().getResponse().getStatus()).isEqualTo(400);
        assertThat(subscriptionOrders.count()).isEqualTo(orderBaseline + 1);
        MockHttpServletRequestBuilder reused = request(HttpMethod.POST,
                "/api/v1/clans/" + clan.getId() + "/subscription-orders")
                .header("Authorization", bearer(owner)).header("Idempotency-Key", "valid-key-12345")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("planCode", plan.getCode(),
                        "planVersion", plan.getVersion() + 1)));
        assertThat(mvc.perform(reused).andReturn().getResponse().getStatus()).isEqualTo(409);
    }

    private JsonNode create(String key, int expectedStatus) throws Exception {
        var result = mvc.perform(request(HttpMethod.POST, "/api/v1/clans/" + clan.getId() + "/subscription-orders")
                .header("Authorization", bearer(owner)).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("planCode", plan.getCode(), "planVersion", plan.getVersion()))))
                .andReturn().getResponse();
        assertThat(result.getStatus()).isEqualTo(expectedStatus);
        return json.readTree(result.getContentAsString()).path("data");
    }

    @Test
    void expirationAndCancelAuditUseCommittedVersionAndReadsDoNotWrite() throws Exception {
        JsonNode first = create("expire-first-key", 201);
        long firstId = first.path("id").asLong();
        new TransactionTemplate(transactions).executeWithoutResult(status -> subscriptionOrders.findById(firstId)
                .orElseThrow().setPaymentExpiresAt(Instant.now().minusSeconds(5)));
        assertThat(send(owner, "GET", "/api/v1/me/subscription-orders/" + firstId, null, 200)
                .at("/data/state").asText()).isEqualTo("EXPIRED");
        assertThat(orderAudits(firstId)).hasSize(1);
        JsonNode second = create("expire-second-key", 201);
        assertAudit(firstId, "SUBSCRIPTION_ORDER_EXPIRED", null, "EXPIRED");
        assertThat(orderAudits(firstId)).hasSize(2);
        long secondId = second.path("id").asLong();
        send(owner, "POST", "/api/v1/me/subscription-orders/" + secondId + "/cancel",
                Map.of("version", second.path("version").asLong()), 200);
        assertAudit(secondId, "SUBSCRIPTION_ORDER_CANCEL", owner.getId(), null);
    }

    @Test
    void receiptsAreAuditedWithoutPrivatePayloadAndExactReplaysDoNotAppend() throws Exception {
        JsonNode created = create("receipt-audit-key", 201);
        long id = created.path("id").asLong();
        String code = created.path("orderCode").asText();
        String failed = notification(code, "515151515", "1200000", "24", "02", false);
        assertThat(ipn(failed)).isEqualTo("00");
        assertAudit(id, "SUBSCRIPTION_PAYMENT_FAILED", null, "PENDING");
        String applied = notification(code, "515151515", "1200000", "00", "00");
        assertThat(ipn(applied)).isEqualTo("00");
        JsonNode appliedMetadata = assertAudit(id, "SUBSCRIPTION_PAYMENT_APPLIED", null, "PAID");
        assertThat(appliedMetadata.path("periodId").asLong()).isPositive();
        assertThat(ipn(applied)).isEqualTo("02");
        assertThat(orderAudits(id)).hasSize(3);
        assertThat(ipn(notification(code, "515151515", "1200000", "00", "00", false))).isEqualTo("00");
        assertAudit(id, "SUBSCRIPTION_PAYMENT_DUPLICATE", null, "PAID");
        assertThat(ipn(notification(code, "616161616", "1200100", "00", "00", false))).isEqualTo("00");
        JsonNode review = assertAudit(id, "SUBSCRIPTION_PAYMENT_REVIEW", null, "PAID");
        assertThat(review.path("reason").asText()).isEqualTo("AMOUNT_MISMATCH");
        assertThat(periods.count()).isEqualTo(periodBaseline + 1);
        assertThat(orderAudits(id)).hasSize(5).allSatisfy(a -> assertThat(a.getDetails())
                .doesNotContain(SECRET, "https:", "vnp_", code, "515151515", owner.getEmail()));
    }

    @Test
    void createAndCancelAuditFailureRollBackAndAllowRetry() throws Exception {
        doThrow(new IllegalStateException("Synthetic audit failure")).when(audits).saveAndFlush(any(AuditLog.class));
        try {
            create("rollback-create-key", 500);
            assertThat(subscriptionOrders.count()).isEqualTo(orderBaseline);
        } finally {
            reset(audits);
        }
        JsonNode created = create("rollback-create-key", 201);
        long id = created.path("id").asLong();
        doThrow(new IllegalStateException("Synthetic audit failure")).when(audits).saveAndFlush(any(AuditLog.class));
        try {
            send(owner, "POST", "/api/v1/me/subscription-orders/" + id + "/cancel",
                    Map.of("version", created.path("version").asLong()), 500);
            var unchanged = subscriptionOrders.findById(id).orElseThrow();
            assertThat(unchanged.getOrderState().name()).isEqualTo("PENDING");
            assertThat(unchanged.getVersion()).isEqualTo(created.path("version").asLong());
            assertThat(orderAudits(id)).hasSize(1);
        } finally {
            reset(audits);
        }
        send(owner, "POST", "/api/v1/me/subscription-orders/" + id + "/cancel",
                Map.of("version", created.path("version").asLong()), 200);
        assertThat(orderAudits(id)).hasSize(2);
    }

    @Test
    void ipnAuditFailureRollsBackReceiptPeriodOrderThenRetryAppliesOnce() throws Exception {
        JsonNode created = create("rollback-ipn-key", 201);
        long id = created.path("id").asLong();
        String signed = notification(created.path("orderCode").asText(), "717171717", "1200000", "00", "00");
        doThrow(new IllegalStateException("Synthetic audit failure")).when(audits).saveAndFlush(any(AuditLog.class));
        try {
            assertThat(ipn(signed)).isEqualTo("99");
            assertThat(paymentEvents.count()).isEqualTo(eventBaseline);
            assertThat(periods.count()).isEqualTo(periodBaseline);
            assertThat(orderAudits(id)).hasSize(1);
            var unchanged = subscriptionOrders.findById(id).orElseThrow();
            assertThat(unchanged.getOrderState().name()).isEqualTo("PENDING");
            assertThat(unchanged.getProviderTransactionNo()).isNull();
            assertThat(unchanged.getVersion()).isEqualTo(created.path("version").asLong());
        } finally {
            reset(audits);
        }
        assertThat(ipn(signed)).isEqualTo("00");
        assertThat(ipn(signed)).isEqualTo("02");
        assertThat(paymentEvents.count()).isEqualTo(eventBaseline + 1);
        assertThat(periods.count()).isEqualTo(periodBaseline + 1);
        assertThat(orderAudits(id)).hasSize(2);
        assertAudit(id, "SUBSCRIPTION_PAYMENT_APPLIED", null, "PAID");
    }

    @Test
    void concurrentIpnCommitsOneReceiptPeriodAndAudit() throws Exception {
        JsonNode created = create("concurrent-ipn-key", 201);
        String signed = notification(created.path("orderCode").asText(), "818181818", "1200000", "00", "00");
        CountDownLatch start = new CountDownLatch(1);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var first = workers.submit(() -> { start.await(); return ipn(signed); });
            var second = workers.submit(() -> { start.await(); return ipn(signed); });
            start.countDown();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("00", "02");
        } finally {
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(paymentEvents.count()).isEqualTo(eventBaseline + 1);
        assertThat(periods.count()).isEqualTo(periodBaseline + 1);
        assertThat(orderAudits(created.path("id").asLong())).hasSize(2);
    }

    private String ipn(String query) throws Exception {
        var response = mvc.perform(request(HttpMethod.GET, "/api/v1/subscriptions/payments/ipn?" + query))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        return json.readTree(response.getContentAsString()).path("RspCode").asText();
    }

    private List<AuditLog> orderAudits(long id) {
        return audits.findAll().stream().filter(a -> "SUBSCRIPTION_ORDER".equals(a.getEntityType())
                && a.getEntityId().equals(id)).toList();
    }

    private JsonNode assertAudit(long id, String action, Long actorId, String toState) throws Exception {
        var matches = orderAudits(id).stream().filter(a -> action.equals(a.getAction())).toList();
        assertThat(matches).hasSize(1);
        AuditLog audit = matches.get(0);
        assertThat(audit.getActor() == null ? null : audit.getActor().getId()).isEqualTo(actorId);
        JsonNode metadata = json.readTree(audit.getDetails());
        assertThat(metadata.path("version").asLong()).isEqualTo(subscriptionOrders.findById(id).orElseThrow().getVersion());
        if (toState != null) {
            assertThat(metadata.path("toState").asText()).isEqualTo(toState);
        }
        if (action.startsWith("SUBSCRIPTION_PAYMENT_")) {
            assertThat(metadata.path("source").asText()).isEqualTo("VNPAY");
            assertThat(paymentEvents.findById(metadata.path("receiptId").asLong()).orElseThrow()
                    .getOrder().getId()).isEqualTo(id);
        }
        return metadata;
    }

    private String notification(String orderCode, String transactionNo, String amount,
                                String response, String status) throws Exception {
        return notification(orderCode, transactionNo, amount, response, status, true);
    }

    private String notification(String orderCode, String transactionNo, String amount,
                                String response, String status, boolean includePayDate) throws Exception {
        Map<String, String> fields = new TreeMap<>();
        fields.put("vnp_TmnCode", "TESTTMN1");
        fields.put("vnp_TxnRef", orderCode);
        fields.put("vnp_TransactionNo", transactionNo);
        fields.put("vnp_Amount", amount);
        fields.put("vnp_ResponseCode", response);
        fields.put("vnp_TransactionStatus", status);
        if (includePayDate) {
            fields.put("vnp_PayDate", LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"))
                    .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")));
        }
        String canonical = fields.entrySet().stream().map(e -> e.getKey() + "="
                + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        String hash = HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        return canonical + "&vnp_SecureHash=" + hash;
    }
}
