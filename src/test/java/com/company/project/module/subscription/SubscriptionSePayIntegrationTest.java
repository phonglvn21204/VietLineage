package com.company.project.module.subscription;

import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionProperty;
import com.company.project.module.subscription.entity.SubscriptionSePayEvent;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import com.company.project.module.subscription.repository.SubscriptionPropertyRepository;
import com.company.project.module.subscription.repository.SubscriptionRepository;
import com.company.project.module.subscription.repository.SubscriptionSePayEventRepository;
import com.company.project.module.subscription.service.SubscriptionSePayService;
import com.company.project.module.subscription.support.SubscriptionSePayGateway;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicLong;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@TestPropertySource(properties = {
        "app.subscription.payment-provider=SEPAY", "app.subscription.initialize-settings=true",
        "app.subscription.sepay.enabled=true", "app.subscription.sepay.worker-enabled=false",
        "app.subscription.sepay.environment=SANDBOX", "app.subscription.sepay.ipn-api-key=synthetic-subscription-key",
        "app.subscription.sepay.bank-code=MB",
        "app.subscription.sepay.account-number=0000123456", "app.subscription.sepay.holder-name=SYNTHETIC PLATFORM"})
class SubscriptionSePayIntegrationTest extends EventIntegrationFixture {
    private static final AtomicLong TRANSACTION_ID = new AtomicLong(System.currentTimeMillis());
    private static final DateTimeFormatter BANK_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");
    private static final String IPN = "/api/v1/subscriptions/payments/sepay/ipn";
    @Autowired private SubscriptionRepository plans;
    @Autowired private SubscriptionPropertyRepository properties;
    @Autowired private SubscriptionOrderRepository orders;
    @Autowired private SubscriptionSePayEventRepository inbox;
    @Autowired private ClanSubscriptionPeriodRepository periods;
    @Autowired private SubscriptionSePayService sepay;
    @Autowired private SubscriptionSePayGateway gateway;
    @SpyBean private AuditLogRepository audits;
    private Subscription plan;

    @BeforeEach
    void subscriptionPlan() {
        plan = plans.saveAndFlush(Subscription.builder().code("SP_" + UUID.randomUUID())
                .name("SePay test plan").price(new BigDecimal("12000.00"))
                .currency("VND").durationDays(30).saleEnabled(true).build());
        properties.saveAndFlush(SubscriptionProperty.builder().subscription(plan).propertyKey("MAX_TREES").propertyValue("2").build());
        properties.saveAndFlush(SubscriptionProperty.builder().subscription(plan).propertyKey("MAX_MEMBERS").propertyValue("50").build());
    }

    @Test
    void checkoutUsesPlatformSnapshotAndOnlyAuthenticatedReceiptGrantsOnePeriod() throws Exception {
        JsonNode order = create("sepay-checkout-key");
        assertThat(order.path("paymentProvider").asText()).isEqualTo("SEPAY");
        assertThat(order.path("paymentUrl").isNull()).isTrue();
        assertThat(order.at("/transfer/accountNumber").asText()).isEqualTo("0000123456");
        assertThat(order.at("/transfer/qrUrl").asText()).contains("https://vietqr.app/img?", "amount=12000", order.path("orderCode").asText());
        assertThat(create("sepay-checkout-key").path("id").asLong()).isEqualTo(order.path("id").asLong());
        assertThat(current()).isEqualTo("FREE");
        ObjectNode event = event(order);
        notify(event, null, 401);
        assertThat(current()).isEqualTo("FREE");
        notify(event, "Apikey synthetic-subscription-key", 200);
        notify(event, "Apikey synthetic-subscription-key", 200);
        SubscriptionSePayEvent receipt = inbox.findByEnvironmentAndBankAccountXidAndTransactionId("SANDBOX", "SEPAY_WEBHOOK",
                event.path("id").asText()).orElseThrow();
        assertThat(receipt.getState()).as("receipt reason=%s, occurred=%s, checkout=%s", receipt.getReason(),
                receipt.getBankOccurredAt(), orders.findById(order.path("id").asLong()).orElseThrow().getCheckoutCreatedAt())
                .isEqualTo("APPLIED");
        Instant observedBefore = Instant.now();
        String activePlan = current();
        Instant observedAfter = Instant.now();
        var appliedPeriod = periods.findFirstByClanIdOrderByEndsAtDesc(clan.getId()).orElseThrow();
        assertThat(activePlan).as("period=%s..%s, observed=%s..%s", appliedPeriod.getStartsAt(),
                appliedPeriod.getEndsAt(), observedBefore, observedAfter).isEqualTo(plan.getCode());
        assertThat(inbox.findByEnvironmentAndBankAccountXidAndTransactionId("SANDBOX", "SEPAY_WEBHOOK",
                event.path("id").asText()).orElseThrow().getState()).isEqualTo("APPLIED");
        long count = periods.count();
        event.put("id", TRANSACTION_ID.incrementAndGet());
        notify(event, "Apikey synthetic-subscription-key", 200);
        assertThat(periods.count()).isEqualTo(count);
    }

    @ParameterizedTest
    @ValueSource(strings = {"transferAmount", "account", "subAccount", "before", "late", "code", "ambiguous", "debit", "zero"})
    void mismatchedOrNonReceiptTransactionsNeverActivate(String kind) throws Exception {
        JsonNode order = create("mismatch-sepay-key");
        ObjectNode e = event(order);
        switch (kind) {
            case "transferAmount" -> e.put("transferAmount", 11999);
            case "account" -> e.put("accountNumber", "9999999999");
            case "subAccount" -> e.put("subAccount", "12345678");
            case "before" -> e.put("transactionDate", "2020-01-01 00:00:00");
            case "late" -> e.put("transactionDate", BANK_DATE.format(LocalDateTime.ofInstant(Instant.parse(order.path("paymentExpiresAt").asText()).plusSeconds(1), ZoneId.of("Asia/Ho_Chi_Minh"))));
            case "code" -> { e.putNull("code"); e.put("content", "unmatched transfer"); }
            case "ambiguous" -> e.put("content", order.path("orderCode").asText() + " VLSFFFFFFFFFFFFFFFF");
            case "debit" -> e.put("transferType", "out");
            case "zero" -> e.put("transferAmount", 0);
            default -> throw new AssertionError(kind);
        }
        notify(e, "Apikey synthetic-subscription-key", "zero".equals(kind) ? 400 : 200);
        assertThat(current()).isEqualTo("FREE");
    }

    @Test
    void changedPayloadForSameProviderIdentityConflicts() throws Exception {
        JsonNode order = create("sepay-identity-key");
        ObjectNode e = event(order);
        notify(e, "Apikey synthetic-subscription-key", 200);
        e.put("transferAmount", 13000);
        notify(e, "Apikey synthetic-subscription-key", 409);
    }

    @Test
    void nullPaymentCodeMatchesMemoAndChangedRecipientCannotReuseTransactionId() throws Exception {
        JsonNode order = create("ordinary-sepay-memo-key");
        ObjectNode e = event(order);
        e.putNull("code");
        notify(e, "Apikey synthetic-subscription-key", 200);
        assertThat(current()).isEqualTo(plan.getCode());
        long count = inbox.count();
        e.put("accountNumber", "9999999999");
        notify(e, "Apikey synthetic-subscription-key", 409);
        assertThat(inbox.count()).isEqualTo(count);
    }

    @Test
    void durableInboxRetriesAfterSettlementRollback() throws Exception {
        JsonNode order = create("sepay-rollback-key");
        ObjectNode e = event(order);
        doThrow(new IllegalStateException("Synthetic audit failure")).when(audits).saveAndFlush(any(AuditLog.class));
        try {
            notify(e, "Apikey synthetic-subscription-key", 200);
            assertThat(current()).isEqualTo("FREE");
            assertThat(inbox.findByEnvironmentAndBankAccountXidAndTransactionId("SANDBOX", "SEPAY_WEBHOOK",
                    e.path("id").asText()).orElseThrow().getState()).isEqualTo("RECEIVED");
        } finally {
            reset(audits);
        }
        sepay.retryPending();
        assertThat(current()).isEqualTo(plan.getCode());
    }

    @Test
    void cancelledOrderDoesNotActivate() throws Exception {
        JsonNode order = create("sepay-cancel-key");
        send(owner, "POST", "/api/v1/clans/" + clan.getId() + "/subscription-orders/" + order.path("id").asLong() + "/cancel",
                java.util.Map.of("version", order.path("version").asLong()), 200);
        notify(event(order), "Apikey synthetic-subscription-key", 200);
        assertThat(current()).isEqualTo("FREE");
    }

    @Test
    void futureClockEventRemainsDurableAndDoesNotGrant() throws Exception {
        JsonNode order = create("sepay-clock-key");
        ObjectNode e = event(order);
        e.put("transactionDate", BANK_DATE.format(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusSeconds(120)));
        notify(e, "Apikey synthetic-subscription-key", 200);
        SubscriptionSePayEvent saved = inbox.findByEnvironmentAndBankAccountXidAndTransactionId("SANDBOX", "SEPAY_WEBHOOK",
                e.path("id").asText()).orElseThrow();
        assertThat(saved.getState()).isEqualTo("RECEIVED");
        assertThat(saved.getReason()).isEqualTo("CLOCK_AHEAD");
        assertThat(current()).isEqualTo("FREE");
    }

    @Test
    void simultaneousCallbacksGrantExactlyOnce() throws Exception {
        JsonNode order = create("sepay-race-key");
        ObjectNode e = event(order);
        long baseline = periods.count();
        CountDownLatch start = new CountDownLatch(1);
        var workers = Executors.newFixedThreadPool(2);
        try {
            var first = workers.submit(() -> { start.await(); notify(e, "Apikey synthetic-subscription-key", 200); return true; });
            var second = workers.submit(() -> { start.await(); notify(e, "Apikey synthetic-subscription-key", 200); return true; });
            start.countDown();
            assertThat(first.get(30, TimeUnit.SECONDS)).isTrue();
            assertThat(second.get(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            workers.shutdownNow();
            assertThat(workers.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(periods.count()).isEqualTo(baseline + 1);
    }

    @Test
    void renewalExtendsExistingTermAndRecipientSnapshotSurvivesConfigurationChange() throws Exception {
        JsonNode first = create("sepay-renew-first");
        notify(event(first), "Apikey synthetic-subscription-key", 200);
        Instant firstEnd = periods.findFirstByClanIdOrderByEndsAtDesc(clan.getId()).orElseThrow().getEndsAt();
        JsonNode second = create("sepay-renew-second");
        String original = gateway.getAccountNumber();
        gateway.setAccountNumber("9999999999");
        try {
            notify(event(second), "Apikey synthetic-subscription-key", 200);
        } finally {
            gateway.setAccountNumber(original);
        }
        var renewed = periods.findFirstByClanIdOrderByEndsAtDesc(clan.getId()).orElseThrow();
        assertThat(renewed.getStartsAt()).isEqualTo(firstEnd);
        assertThat(renewed.getEndsAt()).isEqualTo(firstEnd.plus(30, ChronoUnit.DAYS));
    }

    @Test
    void disabledCheckoutHasNoFallbackAndReaderCannotBuy() throws Exception {
        long before = orders.count();
        gateway.setEnabled(false);
        try {
            assertThat(mvc.perform(post(orderPath()).header("Authorization", bearer(owner))
                    .header("Idempotency-Key", "sepay-disabled-key").contentType("application/json")
                    .content(orderBody())).andReturn().getResponse().getStatus()).isEqualTo(503);
        } finally {
            gateway.setEnabled(true);
        }
        assertThat(mvc.perform(post(orderPath()).header("Authorization", bearer(reader))
                .header("Idempotency-Key", "sepay-reader-key").contentType("application/json")
                .content(orderBody())).andReturn().getResponse().getStatus()).isEqualTo(403);
        assertThat(orders.count()).isEqualTo(before);
    }

    @Test
    void strictWebhookRejectsDuplicateKeysAndQueryBeforeAdmission() throws Exception {
        long before = inbox.count();
        String body = event(create("sepay-strict-key")).toString();
        assertThat(mvc.perform(post(IPN + "?amount=12000").header("Authorization", "Apikey synthetic-subscription-key")
                .contentType("application/json").content(body)).andReturn().getResponse().getStatus()).isEqualTo(400);
        assertThat(mvc.perform(post(IPN).header("Authorization", "Apikey synthetic-subscription-key")
                .contentType("application/json").content(body.replace("{", "{\"transferAmount\":1,")))
                .andReturn().getResponse().getStatus()).isEqualTo(400);
        assertThat(inbox.count()).isEqualTo(before);
    }

    private String orderPath() {
        return "/api/v1/clans/" + clan.getId() + "/subscription-orders";
    }

    private String orderBody() {
        return "{\"planCode\":\"" + plan.getCode() + "\",\"planVersion\":" + plan.getVersion() + "}";
    }

    private JsonNode create(String key) throws Exception {
        var response = mvc.perform(post(orderPath()).header("Authorization", bearer(owner))
                .header("Idempotency-Key", key).contentType("application/json").content(orderBody()))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(201);
        return json.readTree(response.getContentAsString()).path("data");
    }

    private ObjectNode event(JsonNode order) {
        ObjectNode e = json.createObjectNode();
        e.put("gateway", "MBBank");
        e.put("subAccount", "");
        e.put("description", "");
        e.put("accumulated", 0);
        e.put("referenceCode", "");
        e.put("transactionDate", BANK_DATE.format(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"))));
        e.put("accountNumber", "0000123456");
        e.put("code", order.path("orderCode").asText());
        e.put("content", order.path("orderCode").asText());
        e.put("transferType", "in");
        e.put("transferAmount", 12000);
        e.put("id", TRANSACTION_ID.incrementAndGet());
        return e;
    }

    private void notify(ObjectNode e, String auth, int expected) throws Exception {
        var request = post(IPN).contentType("application/json").content(e.toString());
        if (auth != null) {
            request.header("Authorization", auth);
        }
        assertThat(mvc.perform(request).andReturn().getResponse().getStatus()).isEqualTo(expected);
    }

    private String current() throws Exception {
        return send(owner, "GET", "/api/v1/clans/" + clan.getId() + "/subscription", null, 200).at("/data/planCode").asText();
    }
}
