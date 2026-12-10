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
        "app.subscription.payment-provider=VNPAY",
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
    void restorationCreditsCanBeBoughtWithoutSubscription() throws Exception {
        var credits = plans.saveAndFlush(Subscription.builder().code("AI_" + UUID.randomUUID())
                .name("AI credits").price(new BigDecimal("12000"))
                .currency("VND").durationDays(30).saleEnabled(true).build());
        for (var entry : Map.of("MAX_TREES", "0", "MAX_MEMBERS", "0", "MAX_RETRO_RESTORATIONS", "2").entrySet()) {
            properties.saveAndFlush(SubscriptionProperty.builder().subscription(credits)
                    .propertyKey(entry.getKey()).propertyValue(entry.getValue()).build());
        }
        var result = mvc.perform(request(HttpMethod.POST,
                        "/api/v1/clans/" + clan.getId() + "/restoration-package-orders")
                .header("Authorization", bearer(owner)).header("Idempotency-Key", "standalone-ai-credits")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("planCode", credits.getCode(),
                        "planVersion", credits.getVersion())))).andReturn().getResponse();
        assertThat(result.getStatus()).isEqualTo(201);
        JsonNode created = json.readTree(result.getContentAsString()).path("data");
        assertThat(ipn(notification(created.path("orderCode").asText(), "818181818", "1200000", "00", "00")))
                .isEqualTo("00");
        assertThat(periods.count()).isEqualTo(periodBaseline);
        assertThat(subscriptionOrders.findById(created.path("id").asLong()).orElseThrow().getOrderState().name())
                .isEqualTo("PAID");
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

    @Test
    void newOwnerCanCancelPreviousOwnersPendingOrder() throws Exception {
        JsonNode created = create("transfer-cancel-key", 201);
        send(owner, "POST", "/api/v1/clans/" + clan.getId() + "/transfer-ownership",
                Map.of("newOwnerUserId", reader.getId()), 200);
        String path = "/api/v1/me/subscription-orders/" + created.path("id").asLong() + "/cancel";
        Map<String, Long> body = Map.of("version", created.path("version").asLong());
        send(owner, "POST", path, body, 403);
        assertThat(send(reader, "POST", path, body, 200).at("/data/state").asText()).isEqualTo("CANCELLED");
        assertAudit(created.path("id").asLong(), "SUBSCRIPTION_ORDER_CANCEL", reader.getId(), null);
    }

    @Test
    void newOwnerCancelsPaidPlanWithoutLosingRemainingTime() throws Exception {
        properties.saveAndFlush(SubscriptionProperty.builder().subscription(plan)
                .propertyKey("MAX_RETRO_RESTORATIONS").propertyValue("3").build());
        JsonNode created = create("transfer-paid-cancel", 201);
        assertThat(ipn(notification(created.path("orderCode").asText(), "929292921", "1200000", "00", "00")))
                .isEqualTo("00");
        var period = periods.findByOrderId(created.path("id").asLong()).orElseThrow();
        String path = "/api/v1/clans/" + clan.getId() + "/subscription";
        JsonNode before = send(owner, "GET", path, null, 200).path("data");
        JsonNode retroBefore = send(owner, "GET", path + "/usage", null, 200).at("/data/retro");
        send(owner, "POST", "/api/v1/clans/" + clan.getId() + "/transfer-ownership",
                Map.of("newOwnerUserId", reader.getId()), 200);
        send(owner, "POST", path + "/cancel", Map.of("periodId", period.getId()), 403);
        JsonNode cancelled = send(reader, "POST", path + "/cancel", Map.of("periodId", period.getId()), 200).path("data");
        assertThat(cancelled.path("startsAt")).isEqualTo(before.path("startsAt"));
        assertThat(cancelled.path("endsAt")).isEqualTo(before.path("endsAt"));
        assertThat(cancelled.path("planCode")).isEqualTo(before.path("planCode"));
        assertThat(cancelled.path("maxTrees")).isEqualTo(before.path("maxTrees"));
        assertThat(cancelled.path("maxMembers")).isEqualTo(before.path("maxMembers"));
        assertThat(cancelled.path("cancellationRequestedAt").isTextual()).isTrue();
        assertThat(cancelled.path("paidThrough")).isEqualTo(before.path("endsAt"));
        assertThat(send(reader, "GET", path + "/usage", null, 200).at("/data/retro")).isEqualTo(retroBefore);
        assertThat(send(reader, "POST", path + "/cancel", Map.of("periodId", period.getId()), 200).path("data"))
                .isEqualTo(cancelled);
        assertThat(subscriptionOrders.findById(created.path("id").asLong()).orElseThrow().getOrderState().name())
                .isEqualTo("PAID");
        send(reader, "POST", "/api/v1/family-trees", Map.of("clanId", clan.getId(), "name", "Quota still enforced"), 409);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var expired = periods.findById(period.getId()).orElseThrow();
            expired.setStartsAt(Instant.now().minusSeconds(86400));
            expired.setEndsAt(Instant.now().minusSeconds(1));
        });
        assertThat(send(reader, "GET", path, null, 200).at("/data/planCode").asText()).isEqualTo("FREE");
    }

    @Test
    void cancellationKeepsAllPrepaidPeriodsAndManualPaymentCanExtendAgain() throws Exception {
        JsonNode first = create("prepaid-cancel-first", 201);
        assertThat(ipn(notification(first.path("orderCode").asText(), "929292922", "1200000", "00", "00")))
                .isEqualTo("00");
        JsonNode second = create("prepaid-cancel-second", 201);
        assertThat(ipn(notification(second.path("orderCode").asText(), "929292923", "1200000", "00", "00")))
                .isEqualTo("00");
        var firstPeriod = periods.findByOrderId(first.path("id").asLong()).orElseThrow();
        var last = periods.findByOrderId(second.path("id").asLong()).orElseThrow();
        JsonNode pending = create("prepaid-cancel-pending", 201);
        String path = "/api/v1/clans/" + clan.getId() + "/subscription";
        send(owner, "POST", path + "/cancel", Map.of("periodId", firstPeriod.getId()), 409);
        assertThat(periods.findById(last.getId()).orElseThrow().getCancellationRequestedAt()).isNull();
        JsonNode cancelled = send(owner, "POST", path + "/cancel", Map.of("periodId", last.getId()), 200).path("data");
        assertThat(Instant.parse(cancelled.path("paidThrough").asText())).isEqualTo(last.getEndsAt());
        assertThat(periods.findById(firstPeriod.getId()).orElseThrow().getEndsAt()).isEqualTo(firstPeriod.getEndsAt());
        assertThat(subscriptionOrders.findById(pending.path("id").asLong()).orElseThrow().getOrderState().name())
                .isEqualTo("CANCELLED");
        send(owner, "POST", "/api/v1/clans/" + clan.getId() + "/transfer-ownership",
                Map.of("newOwnerUserId", reader.getId()), 200);
        assertThat(send(reader, "GET", path, null, 200).path("data")).isEqualTo(cancelled);
        assertThat(send(reader, "GET", "/api/v1/clans/" + clan.getId() + "/subscription-orders/"
                + first.path("id").asLong(), null, 200).at("/data/state").asText()).isEqualTo("PAID");
        owner = reader;
        JsonNode renewed = create("manual-after-cancel", 201);
        assertThat(ipn(notification(renewed.path("orderCode").asText(), "929292924", "1200000", "00", "00")))
                .isEqualTo("00");
        JsonNode active = send(owner, "GET", path, null, 200).path("data");
        assertThat(active.path("cancellationRequestedAt").isNull()).isTrue();
        assertThat(Instant.parse(active.path("paidThrough").asText())).isAfter(last.getEndsAt());
    }

    @Test
    void cancellationRejectsNonOwnersFreePlanAndMalformedPayload() throws Exception {
        String path = "/api/v1/clans/" + clan.getId() + "/subscription/cancel";
        send(owner, "POST", path, Map.of("periodId", 1), 409);
        send(reader, "POST", path, Map.of("periodId", 1), 403);
        send(newUser(), "POST", path, Map.of("periodId", 1), 403);
        for (Object body : List.of(Map.of("periodId", 0), Map.of("periodId", "1"),
                Map.of("periodId", 1.5), Map.of("periodId", 1, "endsAt", "2026-01-01"), Map.of())) {
            send(owner, "POST", path, body, 400);
        }
        JsonNode pending = create("clan-cancel-scoped", 201);
        String orderPath = "/api/v1/clans/" + clan.getId() + "/subscription-orders/" + pending.path("id").asLong();
        send(owner, "POST", orderPath + "/cancel", Map.of("version", 100), 409);
        var otherClan = newClan(owner);
        send(owner, "POST", "/api/v1/clans/" + otherClan.getId() + "/subscription-orders/"
                + pending.path("id").asLong() + "/cancel", Map.of("version", pending.path("version").asLong()), 404);
        send(owner, "POST", orderPath + "/cancel", Map.of("version", pending.path("version").asLong()), 200);
    }

    @Test
    void cancellationAuditFailureRollsBackAndRetryRecordsOneIntent() throws Exception {
        JsonNode paid = create("paid-cancel-rollback", 201);
        assertThat(ipn(notification(paid.path("orderCode").asText(), "929292925", "1200000", "00", "00")))
                .isEqualTo("00");
        var period = periods.findByOrderId(paid.path("id").asLong()).orElseThrow();
        String path = "/api/v1/clans/" + clan.getId() + "/subscription/cancel";
        doThrow(new IllegalStateException("Synthetic audit failure")).when(audits).saveAndFlush(any(AuditLog.class));
        try {
            send(owner, "POST", path, Map.of("periodId", period.getId()), 500);
            assertThat(periods.findById(period.getId()).orElseThrow().getCancellationRequestedAt()).isNull();
        } finally {
            reset(audits);
        }
        send(owner, "POST", path, Map.of("periodId", period.getId()), 200);
        send(owner, "POST", path, Map.of("periodId", period.getId()), 200);
        var entries = audits.findAll().stream().filter(a -> "SUBSCRIPTION_CANCEL_AT_PERIOD_END".equals(a.getAction())
                && period.getId().equals(a.getEntityId())).toList();
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).getActor().getId()).isEqualTo(owner.getId());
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
        // This order is unrelated to restorationCreditsCanBeBoughtWithoutSubscription (818181818).
        // Both concurrent callbacks below must still reuse one and the same signed notification.
        String transactionNo = "818181819";
        assertThat(subscriptionOrders.existsByProviderTransactionNo(transactionNo)).isFalse();
        String signed = notification(created.path("orderCode").asText(), transactionNo, "1200000", "00", "00");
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
        long orderId = created.path("id").asLong();
        var paidOrder = subscriptionOrders.findById(orderId).orElseThrow();
        assertThat(paidOrder.getOrderState().name()).isEqualTo("PAID");
        assertThat(paidOrder.getProviderTransactionNo()).isEqualTo(transactionNo);
        assertThat(orderAudits(orderId)).hasSize(2);
        assertAudit(orderId, "SUBSCRIPTION_PAYMENT_APPLIED", null, "PAID");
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
