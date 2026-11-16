package com.company.project.module.donation;

import com.company.project.module.donation.entity.BankHubAccount;
import com.company.project.module.donation.entity.BankHubConnection;
import com.company.project.module.donation.entity.DonationPaymentIntent;
import com.company.project.module.donation.entity.SePayBankEvent;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.repository.BankHubAccountRepository;
import com.company.project.module.donation.repository.BankHubConnectionRepository;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.FundAccountRepository;
import com.company.project.module.donation.repository.SePayBankEventRepository;
import com.company.project.module.donation.service.DonationProviderReceiptService;
import com.company.project.module.donation.service.SePayDonationService;
import com.company.project.module.donation.support.SePayBankHubClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import com.company.project.module.donation.model.DonationWindow;
import static org.mockito.Mockito.doCallRealMethod;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doReturn;
import com.company.project.module.donation.enums.ProviderReceiptResult;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@TestPropertySource(properties = {
        "app.donation.sepay.enabled=true",
        "app.donation.sepay.client-id=test-client",
        "app.donation.sepay.client-secret=test-secret",
        "app.donation.sepay.ipn-api-key=test-ipn-key",
        "app.donation.sepay.events-secret-key=test-event-key",
        "app.donation.sepay.completion-redirect-uri=https://example.invalid/bank-complete",
        "app.donation.sepay.worker-enabled=false"
})
class SePayDonationIntegrationTest extends DonationFinancialFixture {
    private static final String IPN = "/api/v1/integrations/sepay/ipn";
    @MockBean private SePayBankHubClient bankHubClient;
    @SpyBean private DonationProviderReceiptService receipts;
    @Autowired private BankHubConnectionRepository connections;
    @Autowired private BankHubAccountRepository bankAccounts;
    @Autowired private FundAccountRepository funds;
    @Autowired private DonationPaymentIntentRepository intents;
    @Autowired private SePayBankEventRepository bankEvents;
    @Autowired private SePayDonationService service;

    @Test
    void ipnRequiresProviderAuthenticationWithoutJwt() throws Exception {
        long baseline = bankEvents.count();
        mvc.perform(post(IPN).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(401));
        mvc.perform(post(IPN).header("Authorization", "Apikey incorrect")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(401));
        mvc.perform(post(IPN).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(401));
        assertThat(bankEvents.count()).isEqualTo(baseline);
        verifyNoInteractions(bankHubClient);
    }

    @Test
    void exactReceiptConfirmsAtomicallyWithProvenanceNoticeAndIdempotentReplay() throws Exception {
        Payment payment = payment();
        ObjectNode payload = payload(payment);
        MvcResult first = ipn(payload, 200);
        assertThat(json.readTree(first.getResponse().getContentAsString()).path("success").asBoolean()).isTrue();
        SePayBankEvent event = event(payload);
        assertThat(event.getStatus()).isEqualTo("CONFIRMED");
        assertThat(event.getReason()).isEqualTo("CONFIRMED");
        assertThat(saved(payment.donation()).getStatus()).isEqualTo(DonationStatus.SUCCESS);
        assertThat(saved(payment.donation()).getConfirmedAmount()).isEqualByComparingTo("100000");
        assertThat(intents.findById(payment.intent().getId()).orElseThrow().getStatus()).isEqualTo("PAID");
        assertThat(jdbc.queryForObject("select count(*) from donation_financial_entries where donation_id=? "
                        + "and source='SEPAY' and kind='SEPAY_RECEIPT' and actor_id is null "
                        + "and proof_id is null and provider_event_id=?", Long.class,
                payment.donation().path("id").longValue(), event.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=? "
                        + "and source='SEPAY' and provider_event_id=? and recorded_by_id is null", Long.class,
                payment.donation().path("id").longValue(), event.getId())).isEqualTo(1);
        assertThat(receiptNotices(event.getId())).isEqualTo(1);
        long version = saved(payment.donation()).getVersion();
        ipn(payload, 200);
        service.process(event.getId());
        assertThat(saved(payment.donation()).getVersion()).isEqualTo(version);
        assertThat(receiptCount(payment)).isEqualTo(1);
        assertThat(receiptNotices(event.getId())).isEqualTo(1);
        assertThat(bankEvents.findByEnvironmentAndBankAccountXidAndTransactionId("SANDBOX",
                payment.intent().getBankAccountXid(), payload.path("transaction_id").asText())).isPresent();
        verifyNoInteractions(bankHubClient);
    }

    @Test
    void duplicateTransactionWithChangedPayloadConflictsWithoutChangingReceipt() throws Exception {
        Payment payment = payment();
        ObjectNode payload = payload(payment);
        ipn(payload, 200);
        payload.put("amount", 100001);
        MvcResult result = ipn(payload, 409);
        assertThat(json.readTree(result.getResponse().getContentAsString()).path("errorCode").asText())
                .isEqualTo("DONATION_COMMAND_CONFLICT");
        assertThat(receiptCount(payment)).isEqualTo(1);
        assertThat(saved(payment.donation()).getConfirmedAmount()).isEqualByComparingTo("100000");
    }

    @ParameterizedTest
    @CsvSource({"ACCOUNT,ACCOUNT_MISMATCH", "AMOUNT,AMOUNT_MISMATCH", "MISSING,MISSING_PAYMENT_CODE",
            "MULTIPLE,AMBIGUOUS_PAYMENT_CODE", "UNKNOWN,UNKNOWN_PAYMENT_CODE"})
    void unmatchedOrAmbiguousReceiptRequiresReviewWithoutCrediting(String mismatch, String reason) throws Exception {
        Payment payment = payment();
        ObjectNode payload = payload(payment);
        switch (mismatch) {
            case "ACCOUNT" -> payload.put("account_number", "another-account");
            case "AMOUNT" -> payload.put("amount", 99999);
            case "MISSING" -> payload.put("content", "Ordinary transfer").putNull("payment_code");
            case "MULTIPLE" -> payload.put("content", payment.intent().getPaymentCode() + " VLAAAAAAAAAAAAAAAA");
            case "UNKNOWN" -> payload.put("content", "VLAAAAAAAAAAAAAAAA").put("payment_code", "VLAAAAAAAAAAAAAAAA");
            default -> throw new IllegalArgumentException("Unknown test case");
        }
        ipn(payload, 200);
        assertThat(event(payload).getStatus()).isEqualTo("REVIEW_REQUIRED");
        assertThat(event(payload).getReason()).isEqualTo(reason);
        assertPending(payment);
    }

    @Test
    void debitIsRecordedWithoutCreditingDonation() throws Exception {
        Payment payment = payment();
        ObjectNode payload = payload(payment).put("transfer_type", "debit");
        ipn(payload, 200);
        assertThat(event(payload).getStatus()).isEqualTo("IGNORED");
        assertThat(event(payload).getReason()).isEqualTo("NOT_A_RECEIPT");
        assertPending(payment);
    }

    @Test
    void ownerQueueAndMissingCodeMatchEnforceAclAndExactAmount() throws Exception {
        Payment payment = payment();
        ObjectNode payload = payload(payment).put("content", "Transfer without memo").putNull("payment_code");
        ipn(payload, 200);
        SePayBankEvent event = event(payload);
        String path = queuePath();
        api(reader, "GET", path, null, 403);
        api(newUser(), "GET", path, null, 403);
        JsonNode queue = api(owner, "GET", path, null, 200);
        assertThat(queue.path("content").findValuesAsText("transactionId"))
                .containsExactly(payload.path("transaction_id").asText());
        Map<String, Object> review = Map.of("expectedVersion", event.getVersion(), "donationId",
                payment.donation().path("id").longValue(), "decision", "MATCH", "reason", "Matched bank statement");
        api(reader, "POST", path + "/" + event.getId() + "/review", review, 403);
        JsonNode matched = api(owner, "POST", path + "/" + event.getId() + "/review", review, 200);
        assertThat(matched.path("status").asText()).isEqualTo("CONFIRMED");
        assertThat(matched.path("reviewReason").asText()).isEqualTo("Matched bank statement");
        assertThat(bankEvents.findById(event.getId()).orElseThrow().getReviewedById()).isEqualTo(owner.getId());
        assertThat(receiptCount(payment)).isEqualTo(1);
        api(owner, "POST", path + "/" + event.getId() + "/review", review, 409);
    }

    @Test
    void ownerCannotOverrideAmountMismatchByMatchingManually() throws Exception {
        Payment payment = payment();
        ObjectNode payload = payload(payment).put("amount", 99999);
        ipn(payload, 200);
        SePayBankEvent event = event(payload);
        JsonNode reviewed = api(owner, "POST", queuePath() + "/" + event.getId() + "/review",
                Map.of("expectedVersion", event.getVersion(), "donationId", payment.donation().path("id").longValue(),
                        "decision", "MATCH", "reason", "Check amount"), 200);
        assertThat(reviewed.path("status").asText()).isEqualTo("REVIEW_REQUIRED");
        assertThat(reviewed.path("reason").asText()).isEqualTo("AMOUNT_MISMATCH");
        assertPending(payment);
    }

    @Test
    void processingFailureKeepsDurableInboxAndRetryConfirmsOnce() throws Exception {
        Payment payment = payment();
        ObjectNode payload = payload(payment);
        doThrow(new IllegalStateException("Synthetic transient failure")).doCallRealMethod().when(receipts)
                .confirm(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(BigDecimal.class), any());
        ipn(payload, 200);
        SePayBankEvent event = event(payload);
        assertThat(event.getStatus()).isEqualTo("RECEIVED");
        assertPending(payment);
        // The retry discovers persisted admission rather than requiring the original HTTP payload in RAM.
        assertThat(service.retryPending(100)).isGreaterThanOrEqualTo(1);
        assertThat(bankEvents.findById(event.getId()).orElseThrow().getStatus()).isEqualTo("CONFIRMED");
        assertThat(receiptCount(payment)).isEqualTo(1);
        service.process(event.getId());
        assertThat(receiptCount(payment)).isEqualTo(1);
    }

    @Test
    void realSandboxExtraFieldsAreAcceptedAndReplayIsIdempotent() throws Exception {
        Payment payment = payment();
        ObjectNode payload = payload(payment).put("id", 123).put("bank_account_id", "internal-account-7");
        ipn(payload, 200);
        payload.remove("id"); payload.remove("bank_account_id");
        ipn(payload, 200);
        assertThat(receiptCount(payment)).isEqualTo(1);
    }

    @Test
    void workerRechecksUnreviewedClockErrorThroughTheNormalReceiptGuards() throws Exception {
        Payment payment = payment(); ObjectNode payload = payload(payment);
        doReturn(ProviderReceiptResult.INVALID_BANK_TIME).doCallRealMethod().when(receipts)
            .confirm(anyLong(),anyLong(),anyString(),anyString(),anyString(),any(BigDecimal.class),any());
        ipn(payload,200);
        assertThat(event(payload).getReason()).isEqualTo("INVALID_BANK_TIME");
        assertPending(payment);
        service.retryPending(100);
        assertThat(event(payload).getStatus()).isEqualTo("CONFIRMED");
        assertThat(event(payload).getReviewedById()).isNull();
        service.retryPending(100);
        assertThat(receiptCount(payment)).isEqualTo(1);
    }

    @Test
    void automaticClockRecoveryNeverReopensAnOwnerReviewedEvent() throws Exception {
        Payment payment = payment(); ObjectNode payload = payload(payment);
        doReturn(ProviderReceiptResult.INVALID_BANK_TIME).when(receipts)
            .confirm(anyLong(),anyLong(),anyString(),anyString(),anyString(),any(BigDecimal.class),any());
        ipn(payload,200);
        var event = event(payload);
        api(owner,"POST",queuePath()+"/"+event.getId()+"/review",Map.of("expectedVersion",event.getVersion(),
            "donationId",payment.donation().path("id").asLong(),"decision","MATCH","reason","Owner examined the bank time"),200);
        doCallRealMethod().when(receipts)
            .confirm(anyLong(),anyLong(),anyString(),anyString(),anyString(),any(BigDecimal.class),any());
        service.retryPending(100); service.process(event.getId());
        assertPending(payment);
        assertThat(event(payload).getReviewedById()).isEqualTo(owner.getId());
    }

    @Test
    void workerCannotCreditABankTimeBeforeTheIntentOrInTheFuture() throws Exception {
        Payment payment = payment();
        for(var time : new LocalDateTime[]{payment.intent().getIssuedAt().minusSeconds(1),
                LocalDateTime.now(DonationWindow.BUSINESS_ZONE).plusDays(1).withNano(0)}) {
            ObjectNode payload = payload(payment).put("transaction_date",time.toString());
            ipn(payload,200); service.retryPending(100); service.process(event(payload).getId());
            assertThat(event(payload).getStatus()).isEqualTo("REVIEW_REQUIRED");
            assertPending(payment);
        }
    }

    @Test
    void clockRecoveryStillRefusesAMismatchedAmount() throws Exception {
        Payment payment = payment(); ObjectNode payload = payload(payment).put("amount",99999);
        doReturn(ProviderReceiptResult.INVALID_BANK_TIME).doCallRealMethod().when(receipts)
            .confirm(anyLong(),anyLong(),anyString(),anyString(),anyString(),any(BigDecimal.class),any());
        ipn(payload,200); service.retryPending(100);
        assertThat(event(payload).getReason()).isEqualTo("AMOUNT_MISMATCH");
        assertPending(payment);
    }

    private Payment payment() throws Exception {
        JsonNode fund = account();
        String provider = "account-" + UUID.randomUUID();
        BankHubConnection connection = connections.saveAndFlush(BankHubConnection.builder().clan(clan)
                .environment("SANDBOX").companyId("company-" + UUID.randomUUID()).authorizedBy(owner).build());
        bankAccounts.saveAndFlush(BankHubAccount.builder().connection(connection).clan(clan).environment("SANDBOX")
                .providerAccountId(provider).bankCode("FAKE-TEST-ONLY").accountNumber(fund.path("accountNumber").asText())
                .holderName(fund.path("holderName").asText()).qrAccountNumber(fund.path("accountNumber").asText())
                .qrHolderName(fund.path("holderName").asText()).fundAccount(funds.findById(fund.path("id").longValue()).orElseThrow())
                .authorizedBy(owner).state("ACTIVE").verifiedAt(Instant.now()).build());
        JsonNode donation = pending(reader, campaign(fund, null), 100000);
        DonationPaymentIntent intent = intents.findByDonationId(donation.path("id").longValue()).orElseThrow();
        return new Payment(donation, intent);
    }

    private ObjectNode payload(Payment payment) {
        DonationPaymentIntent intent = payment.intent();
        return json.createObjectNode().put("gateway", "FAKE-TEST-ONLY")
                .put("transaction_date", intent.getIssuedAt().toString()).put("account_number", intent.getAccountNumber())
                .put("bank_account_xid", intent.getBankAccountXid()).putNull("va")
                .put("payment_code", intent.getPaymentCode()).put("content", "Transfer " + intent.getPaymentCode())
                .put("transfer_type", "credit").put("amount", 100000).put("reference_code", "FT-TEST")
                .put("accumulated", 0).put("transaction_id", "tx-" + UUID.randomUUID());
    }

    private MvcResult ipn(ObjectNode payload, int expected) throws Exception {
        MvcResult result = mvc.perform(post(IPN).header("Authorization", "Apikey test-ipn-key")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload))).andReturn();
        assertThat(result.getResponse().getStatus()).as("IPN response %s", result.getResponse().getContentAsString())
                .isEqualTo(expected);
        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        return result;
    }

    private SePayBankEvent event(ObjectNode payload) {
        return bankEvents.findByEnvironmentAndBankAccountXidAndTransactionId("SANDBOX",
                payload.path("bank_account_xid").asText(), payload.path("transaction_id").asText()).orElseThrow();
    }

    private void assertPending(Payment payment) {
        assertThat(saved(payment.donation()).getStatus()).isEqualTo(DonationStatus.PENDING);
        assertThat(saved(payment.donation()).getConfirmedAmount()).isEqualByComparingTo("0");
        assertThat(receiptCount(payment)).isZero();
    }

    private long receiptCount(Payment payment) {
        return jdbc.queryForObject("select count(*) from donation_financial_entries where donation_id=? and source='SEPAY'",
                Long.class, payment.donation().path("id").longValue());
    }

    private long receiptNotices(Long eventId) {
        return jdbc.queryForObject("select count(*) from donation_notices n join donation_financial_entries e "
                + "on e.id=n.entry_id where e.provider_event_id=?", Long.class, eventId);
    }

    private String queuePath() {
        return "/api/v1/clans/" + clan.getId() + "/donation-bank-transactions";
    }

    private record Payment(JsonNode donation, DonationPaymentIntent intent) {
    }
}
